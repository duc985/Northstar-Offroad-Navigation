package app.northstar.camera

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.northstar.core.camera.CameraButton
import app.northstar.core.camera.CameraMaker
import app.northstar.core.camera.CameraPhase
import app.northstar.core.camera.CameraView
import app.northstar.core.camera.PairedCamera
import app.northstar.module.ModuleHost
import app.northstar.ui.Button
import app.northstar.ui.Card
import app.northstar.ui.FilledTonalButton
import app.northstar.ui.ChoiceChips
import app.northstar.ui.Divider
import app.northstar.ui.Hint
import app.northstar.ui.IconButton
import app.northstar.ui.IconSquare
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.RenameDialog
import app.northstar.ui.TextButton
import app.northstar.ui.TileGrid
import app.northstar.ui.ToggleGrid
import app.northstar.ui.ToggleRow
import app.northstar.ui.ToggleTile
import kotlinx.coroutines.delay

/** Settings › Camera, below the module's switch. */
@Composable
internal fun CameraPage(host: ModuleHost) {
    val context = host.context
    val cameras by CameraHub.cameras.collectAsState()
    val views by CameraHub.views.collectAsState()
    val onMap by CameraHub.onMap.collectAsState()
    val hidden by CameraHub.hidden.collectAsState()
    val keep by CameraHub.keepReady.collectAsState()
    val button by CameraHub.button.collectAsState()
    var permitted by remember { mutableStateOf(CameraHub.allowed(context)) }
    var searching by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permitted = CameraHub.allowed(context); if (permitted) searching = true }
    // Allowed in Android's settings meanwhile
    LaunchedEffect(Unit) { while (true) { delay(1_000); permitted = CameraHub.allowed(context) } }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!permitted) Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Northstar needs “Nearby devices” (Bluetooth) to reach your cameras.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { ask.launch(CameraHub.permissions) }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Allow Bluetooth") }
            }
        }
        val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 700.dp
        TileGrid(cameras, columns = if (wide) 2 else 1) { c, m -> Box(m) { CameraCard(c, views[c.address] ?: CameraView(), hidden = onMap && c.address in hidden) } }
        if (searching) SearchCard(host, cameras) { searching = false }
        else if (cameras.size < PairedCamera.MAX) FilledTonalButton(
            onClick = { if (permitted) searching = true else ask.launch(CameraHub.permissions) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
        ) { Icon(NorthstarIcons.Add, null, Modifier.size(24.dp)); Spacer(Modifier.width(8.dp)); Text("Add camera", style = MaterialTheme.typography.titleMedium) }
        ToggleGrid(
            { m -> ToggleTile(NorthstarIcons.Map, "Show on map", "Record button and battery", onMap, m) { CameraHub.setOnMap(it) } },
            { m -> ToggleTile(NorthstarIcons.Clock, "Keep camera ready", "While riding: starts faster, uses more camera battery", keep, m) { CameraHub.setKeepReady(it) } },
        )
        Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Remote button for start / stop", style = MaterialTheme.typography.titleMedium)
                ChoiceChips(CameraButton.entries.map { it.label }, { CameraButton.entries[it] == button }, height = 52.dp) { CameraHub.setButton(CameraButton.entries[it]) }
                Text(
                    when (button) {
                        CameraButton.OFF -> "The remote doesn't start any camera."
                        CameraButton.A_TWICE -> "Starts every camera with “Start with remote”. If one is recording, it stops them all. Works while the map follows you and no button is framed."
                        CameraButton.B_HELD -> "Starts every camera with “Start with remote”. If one is recording, it stops them all. Holding B then no longer saves a waypoint."
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (cameras.isEmpty() || cameras.any { it.maker == CameraMaker.INSTA360 })
            Hint("Insta360: on the camera, switch on “Bluetooth Wakeup” (Settings › General). A sleeping camera then needs about 20 seconds to start, an awake one about 3.")
        if (cameras.isEmpty() || cameras.any { it.maker == CameraMaker.GOPRO })
            Hint("GoPro: a camera that has just fallen asleep needs about 12 seconds to start, a connected one about 1. After a long sleep or switched off with its button: not tried yet.")
        Hint("A camera serves one device at a time: close the Insta360 or GoPro app before you ride. If Northstar says “restart camera”, switch the camera off and on. Tried so far: Insta360 Ace Pro 2 and GoPro MAX.")
    }
}

@Composable
private fun CameraCard(c: PairedCamera, v: CameraView, hidden: Boolean) {
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    if (renaming) RenameDialog(c.label, { renaming = false }) { renaming = false; CameraHub.rename(c.address, it) }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text("Remove “${c.label}”?") },
        text = { Text(if (v.phase.recording) "It goes on recording until you stop it on the camera." else "You can add it again at any time.") },
        confirmButton = { TextButton(onClick = { removing = false; CameraHub.remove(c.address) }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancel") } },
    )
    Card {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconSquare(NorthstarIcons.Camera)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(c.label, style = MaterialTheme.typography.titleMedium)
                FlowRow(Modifier.heightIn(min = 20.dp), itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val (text, color) = state(v)
                    Text(text, style = MaterialTheme.typography.bodySmall, color = color ?: MaterialTheme.colorScheme.onSurfaceVariant)
                    BatteryLevel(v.battery ?: c.battery, 13)
                }
            }
            IconButton(onClick = { renaming = true }) { Icon(NorthstarIcons.Edit, "Rename camera") }
            IconButton(onClick = { removing = true }) { Icon(NorthstarIcons.Delete, "Remove camera") }
        }
        v.untried?.let { Text("$it: not tried with Northstar yet, it may not work.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
        v.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = NorthstarColors.Warn, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
        if (hidden) Row(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Hidden on the map, the last start did not find it.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { CameraHub.showTile(c.address) }) { Text("Show") }
        }
        Divider()
        ToggleRow("Start with remote", "", c.withRemote) { CameraHub.setWithRemote(c.address, it) }
    }
}

private fun state(v: CameraView): Pair<String, Color?> = when (v.phase) {
    CameraPhase.RECORDING, CameraPhase.STOPPING -> "Recording" to NorthstarColors.Danger
    CameraPhase.UNKNOWN, CameraPhase.LOOKING -> "Lost while recording" to NorthstarColors.Warn
    CameraPhase.UNREACHABLE -> "Not reachable" to NorthstarColors.Warn
    CameraPhase.SILENT -> "Restart the camera" to NorthstarColors.Warn
    CameraPhase.NOT_STARTED -> "Not recording" to NorthstarColors.Warn
    CameraPhase.WAKING, CameraPhase.STARTING -> (if (v.connected) "Connecting …" else "Looking for the camera …") to null
    CameraPhase.READY -> if (v.connected) "Connected" to NorthstarColors.Trail else "Not connected" to null
}

/** Cameras nearby; a tap pairs one. */
@Composable
private fun SearchCard(host: ModuleHost, paired: List<PairedCamera>, onClose: () -> Unit) {
    var found by remember { mutableStateOf<List<FoundCamera>>(emptyList()) }
    var running by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (host.debugBuild) found = CameraHub.DEMOS
        problem = searchCameras(host.context, SEARCH_MS) { found = found + it }
        running = false
    }
    Card {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (running) "Looking for cameras …" else "Cameras nearby", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (running) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            IconButton(onClick = onClose) { Icon(NorthstarIcons.Close, "Close the search") }
        }
        for (f in found.filter { f -> paired.none { it.address == f.address } }) {
            Divider()
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Pair") { CameraHub.add(f.name, f.address, f.maker); onClose() }.heightIn(min = 60.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NorthstarIcons.Camera, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(f.name, style = MaterialTheme.typography.titleMedium)
                    Text(f.maker.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(NorthstarIcons.Add, "Pair")
            }
        }
        problem?.let { Hint(it) }
        if (!running && problem == null && found.isEmpty()) Hint("No camera found. Switch it on, close the Insta360 or GoPro app on every phone nearby and search again.")
        else if (running && found.isEmpty()) Hint("The camera must be switched on and not connected to its maker’s app.")
        // Also with another camera in the list: a GoPro missing there has its own reason
        if (problem == null && found.none { it.maker == CameraMaker.GOPRO }) Hint("A GoPro must be in pairing mode the first time (in its connection menu).")
    }
}

private const val SEARCH_MS = 20_000L
