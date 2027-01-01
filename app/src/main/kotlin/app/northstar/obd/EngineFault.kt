package app.northstar.obd

import android.content.Context
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.northstar.core.obd.Dtc
import app.northstar.screen.PanelButton
import app.northstar.screen.ToolDialog
import app.northstar.screen.ToolHint
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.depth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Engine fault light on the riding dashboard, there whenever engine data are turned on (`Settings.engineData`): light gray like
 * a lamp that is off, yellow while the fault memory holds codes seen twice in a row. A tap opens them with the explanation and
 * "Clear". Only on the dashboard, between coolant and battery (not on the map).
 */
@Composable
internal fun EngineFaultLight(modifier: Modifier = Modifier) {
    val obd by ObdHub.state.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    val fault = obd.faults.isNotEmpty()
    val shape = RoundedCornerShape(8.dp)
    // Small light, large touch area around it (gloves)
    Box(
        modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = if (fault) "Engine fault" else "Fault memory", onClick = { open = true }),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(30.dp).depth(shape, if (fault) NorthstarColors.Attention else LampOff, null), contentAlignment = Alignment.Center) {
            Icon(
                NorthstarIcons.Engine, if (fault) "Engine fault" else "No engine fault",
                tint = if (fault) NorthstarColors.Night else NorthstarColors.Muted, modifier = Modifier.size(22.dp),
            )
        }
    }
    if (open) EngineFaultDialog(obd) { open = false; ObdHub.clearingSeen() }
}

/** Background of the light without a fault: dark, so the gray symbol reads on the map and on the panel. */
private val LampOff = Color(0xFF263238)

/** The stored codes with their texts; "Clear" asks once more before the memory is cleared. */
@Composable
private fun EngineFaultDialog(obd: ObdState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val texts by produceState<Map<String, String>?>(null) { value = withContext(Dispatchers.IO) { texts(context) } }
    val clearing by ObdHub.clearing.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(clearing) { if (clearing != ClearFaults.IDLE) confirm = false }
    val neutral = MaterialTheme.colorScheme.surfaceContainerHighest
    ToolDialog("Engine fault", onDismiss, scroll = false) {
        Column(Modifier.weight(1f, fill = false).heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (code in obd.faults) Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = neutral) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(code, style = MaterialTheme.typography.titleLarge, color = NorthstarColors.Attention, modifier = Modifier.width(92.dp))
                    Text(texts?.let { it[code] ?: Dtc.generic(code) }.orEmpty(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
            if (obd.faults.isEmpty()) Text(if (!obd.readsFaults) "Fault codes not read." else if (obd.faultsChecked) "No stored faults." else "Not read yet.", style = MaterialTheme.typography.bodyLarge)
        }
        val connected = obd.link == ObdLink.CONNECTED
        ToolHint(
            when {
                clearing == ClearFaults.RUNNING -> "Clearing …"
                clearing == ClearFaults.DONE -> "Cleared. A fault that is still there shows up again after a few minutes of riding."
                clearing == ClearFaults.FAILED -> "Not cleared. Stop the engine, leave the ignition on and try again."
                confirm -> "Clear the fault memory? The codes are gone then – note them down for the workshop first. A fault that is still there comes back."
                !obd.readsFaults -> "The WunderLINQ sends no fault codes. They need an OBD2 adapter (Settings › OBD2)."
                obd.link == ObdLink.OFF -> "OBD2 is switched off (Settings › OBD2): no fault memory is read."
                !connected && !obd.faultsChecked -> "The adapter is not connected."
                !connected -> "The adapter is not connected: this is what was read last."
                !obd.faultsChecked -> "Northstar reads the fault memory once the engine has been running for two minutes."
                else -> "Read from the engine control. If the bike runs badly or the warning lamp blinks, stop and have it checked."
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (confirm) {
                PanelButton("Cancel", neutral, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f)) { confirm = false }
                PanelButton("Clear now", NorthstarColors.Danger, NorthstarColors.Night, Modifier.weight(1f)) { ObdHub.clearFaults() }
            } else {
                if (obd.faults.isNotEmpty() && connected && clearing != ClearFaults.RUNNING) {
                    PanelButton("Clear …", neutral, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f)) { ObdHub.clearingSeen(); confirm = true }
                }
                PanelButton("Close", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Modifier.weight(1f), onClick = onDismiss)
            }
        }
    }
}

/** Code texts of the app's asset, read when the dialog opens. */
private fun texts(context: Context): Map<String, String> =
    runCatching { Dtc.texts(context.assets.open("obd_dtc_en.json").bufferedReader().use { it.readText() }) }
        .onFailure { Log.e("Obd", "fault code texts", it) }.getOrDefault(emptyMap())
