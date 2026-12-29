package app.northstar.obd

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.northstar.ui.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.settings.Settings

/** (Re)starts the OBD2 connection loop with the saved adapter; a found adapter is remembered in the settings. */
fun startObd(context: Context, settings: Settings) {
    val main = Handler(Looper.getMainLooper())
    ObdHub.start(context, settings.obdMac) { mac, name ->
        main.post { if (settings.obdMac != mac || settings.obdName != name) { settings.obdName = name; settings.obdMac = mac } }
    }
}

/** Keeps the OBD2 connection running while the map screen is open and OBD2 is on. */
@Composable
fun ObdSync(settings: Settings) {
    val context = LocalContext.current
    val enabled = settings.obdEnabled
    val wunderLinq = settings.wunderLinqData
    DisposableEffect(enabled, wunderLinq) {
        if (wunderLinq) WunderLinqData.start(context) else if (enabled) startObd(context, settings)
        onDispose { if (wunderLinq) WunderLinqData.stop(); ObdHub.stop() }
    }
}

/**
 * Choice of the OBD2 adapter (tap on "OBD2" on the dashboard): automatic search among the paired devices or one of
 * them. Adapters have to be paired in Android's Bluetooth settings first (PIN usually 1234 or 0000).
 */
@Composable
fun ObdPickerDialog(settings: Settings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var granted by remember { mutableStateOf(ObdHub.hasPermission(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; refresh++ }
    LaunchedEffect(Unit) { if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ask.launch(Manifest.permission.BLUETOOTH_CONNECT) }
    val devices = remember(granted, refresh) { ObdHub.pairedDevices(context) }

    fun choose(mac: String?, name: String?) {
        settings.obdMac = mac; settings.obdName = name
        if (settings.obdEnabled) startObd(context, settings) else settings.useObd(true)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("OBD2 adapter") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (!granted) Text("Northstar needs the permission \"Nearby devices\" to talk to the adapter.", color = MaterialTheme.colorScheme.error)
                Row("Automatic", "Tries the saved adapter, else paired devices named OBD, ELM, vLinker …", settings.obdMac == null) { choose(null, null) }
                devices.forEach { d -> Row(d.name, d.mac + if (d.likely) " · OBD2 adapter?" else "", settings.obdMac == d.mac) { choose(d.mac, d.name) } }
                if (granted && devices.isEmpty()) Text("No paired Bluetooth devices. Pair the adapter in the Bluetooth settings (PIN usually 1234 or 0000).", modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { context.startActivity(Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Pair …") }
        },
        dismissButton = {
            if (settings.obdEnabled) TextButton(onClick = { settings.obdEnabled = false; onDismiss() }) { Text("OBD2 off") }
            else TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun Row(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text((if (selected) "● " else "○ ") + title, fontSize = 18.sp, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
