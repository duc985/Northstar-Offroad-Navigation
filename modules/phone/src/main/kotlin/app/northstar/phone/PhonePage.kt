package app.northstar.phone

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.northstar.core.phone.PhoneBanner
import app.northstar.core.phone.PhoneCategory
import app.northstar.core.phone.PhoneNote
import app.northstar.module.ModuleHost
import app.northstar.ui.Button
import app.northstar.ui.Card
import app.northstar.ui.Divider
import app.northstar.ui.FilledTonalButton
import app.northstar.ui.Hint
import app.northstar.ui.IconButton
import app.northstar.ui.IconSquare
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SectionTitle
import app.northstar.ui.TextButton
import app.northstar.ui.ToggleGrid
import app.northstar.ui.ToggleRow
import app.northstar.ui.ToggleTile
import kotlinx.coroutines.delay

/** Settings › iPhone, below the module's switch. */
@Composable
internal fun PhonePage(host: ModuleHost) {
    val context = host.context
    val address by PhoneHub.address.collectAsState()
    val apps by PhoneHub.apps.collectAsState()
    val hideText by PhoneHub.hideText.collectAsState()
    val calls by PhoneHub.calls.collectAsState()
    var permitted by remember { mutableStateOf(PhonePairing.allowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permitted = PhonePairing.allowed(context) }
    // Allowed in Android's settings meanwhile
    LaunchedEffect(Unit) { while (true) { delay(1_000); permitted = PhonePairing.allowed(context) } }
    LaunchedEffect(permitted) { if (permitted) PhoneHub.connect() }
    // Nobody is looking any more: no search and no waiting in the background
    DisposableEffect(Unit) { onDispose { PhonePairing.cancel() } }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!permitted) Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Northstar needs “Nearby devices” (Bluetooth) to reach your iPhone.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { ask.launch(PhonePairing.permissions) }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Allow Bluetooth") }
            }
        } else if (address != null) IphoneCard() else ConnectCard(host)

        SectionTitle("What you see")
        PhoneBannerCard(EXAMPLE, hideText)
        ToggleGrid(
            { m -> ToggleTile(NorthstarIcons.Hidden, "Hide text", "Only who it is from", hideText, m) { PhoneHub.setHideText(it) } },
            { m -> ToggleTile(NorthstarIcons.Call, "Calls", "As long as it rings", calls, m) { PhoneHub.setCalls(it) } },
        )
        if (apps.all.isEmpty()) Hint("Messages from messengers are shown. Every app that sends something is listed here afterwards, with a switch of its own.")
        else {
            Card {
                for ((i, a) in apps.all.sortedBy { it.name.ifEmpty { it.id }.lowercase() }.withIndex()) {
                    if (i > 0) Divider()
                    ToggleRow(a.name.ifEmpty { a.id }, "", a.on) { PhoneHub.setApp(a.id, it) }
                }
            }
            Hint("Apps are listed once they have sent something. New messengers are on, all others off.")
        }
        if (host.debugBuild) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { PhoneHub.demo(call = false) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Demo message") }
            FilledTonalButton(onClick = { PhoneHub.demo(call = true) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Demo call") }
        }
        Hint("Shown for 5 seconds on the map, a tap hides it. What arrives while the iPhone is out of reach is not shown later. Names and texts are never saved. Tried with one iPhone so far; Android phones are not supported.")
    }
}

private val EXAMPLE = PhoneBanner.Shown(PhoneNote(0, PhoneCategory.SOCIAL, "", "Example", "Anna", "At the fuel station. Coffee?"), 0)

@Composable
private fun IphoneCard() {
    val state by PhoneHub.state.collectAsState()
    val tried by PhoneHub.tried.collectAsState()
    var removing by remember { mutableStateOf(false) }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text("Remove the iPhone?") },
        text = { Text("Its messages are no longer shown. To end the pairing too, remove it in Android’s Bluetooth settings and this device on the iPhone.") },
        confirmButton = { TextButton(onClick = { removing = false; PhoneHub.forget() }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancel") } },
    )
    Card {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconSquare(NorthstarIcons.Message)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Your iPhone", style = MaterialTheme.typography.titleMedium)
                val (text, color) = words(state)
                Text(text, style = MaterialTheme.typography.bodySmall, color = color ?: MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { removing = true }) { Icon(NorthstarIcons.Delete, "Remove the iPhone") }
        }
        when (state) {
            LinkState.REFUSED -> Advice(SHARE.replaceFirstChar { it.uppercase() })
            LinkState.LISTENING -> if (!tried) Advice("Try it: let somebody send you a message. If nothing appears: $SHARE")
            LinkState.UNPAIRED -> Advice("The pairing was removed in Android’s settings. Remove the iPhone here and connect it again.")
            LinkState.WAITING -> Advice("It connects by itself when the iPhone is near and its Bluetooth is on.")
            else -> Unit
        }
    }
}

private const val SHARE = "on the iPhone open Settings › Bluetooth, tap ⓘ next to this device and switch on “Share System Notifications”."

@Composable
private fun Advice(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))

private fun words(s: LinkState): Pair<String, Color?> = when (s) {
    LinkState.LISTENING -> "Connected" to NorthstarColors.Trail
    LinkState.REFUSED -> "Connected, but it shares no messages" to NorthstarColors.Warn
    LinkState.UNPAIRED -> "Not paired any more" to NorthstarColors.Warn
    LinkState.NO_BLUETOOTH -> "Bluetooth is off" to NorthstarColors.Warn
    LinkState.CONNECTING, LinkState.ASKING -> "Connecting …" to null
    LinkState.PAIRING -> "Confirm on both devices" to null
    LinkState.WAITING, LinkState.OFF -> "Not in reach" to null
}

@Composable
private fun ConnectCard(host: ModuleHost) {
    val v by PhonePairing.view.collectAsState()
    val state by PhoneHub.state.collectAsState()
    val busy = v.step == PhonePairing.Step.SEARCHING || v.step == PhonePairing.Step.PAIRING || v.step == PhonePairing.Step.WAITING
    Card {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (v.step) {
                    PhonePairing.Step.SEARCHING -> "Looking for the iPhone …"
                    PhonePairing.Step.PAIRING -> "Confirm the number on both devices"
                    PhonePairing.Step.WAITING -> if (state == LinkState.PAIRING) "Confirm on both devices" else "Waiting for the iPhone …"
                    else -> "Connect your iPhone"
                },
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
            )
            if (busy) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                IconButton(onClick = { PhonePairing.cancel() }) { Icon(NorthstarIcons.Close, "Cancel") }
            }
        }
        Advice(
            if (v.step == PhonePairing.Step.WAITING) "On the iPhone, open Settings › Bluetooth and tap the name of this device. If it isn’t in the list, connect to it once with the free iPhone app nRF Connect."
            else "On the iPhone, open Settings › Bluetooth and leave that page open. Allow it to share notifications when it asks.",
        )
        for (c in v.found) {
            Divider()
            Row(
                Modifier.fillMaxWidth().clickable(enabled = v.step != PhonePairing.Step.PAIRING, role = Role.Button, onClickLabel = "Connect") { PhonePairing.pick(c.address) }.heightIn(min = 60.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NorthstarIcons.Bluetooth, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium)
                    if (c.paired) Text("Paired with this device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(NorthstarIcons.Add, "Connect")
            }
        }
        val none = v.step == PhonePairing.Step.FOUND && v.found.isEmpty()
        (v.problem ?: if (none) "No phone found. Try the other way round: let the iPhone find this device." else null)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = NorthstarColors.Warn, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        if (!busy) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { PhonePairing.search(host.context) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(NorthstarIcons.Search, null, Modifier.size(24.dp)); Spacer(Modifier.width(8.dp)); Text("Search for the iPhone")
            }
            FilledTonalButton(onClick = { PhonePairing.beFound(host.context) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Let the iPhone find this device") }
        }
    }
}
