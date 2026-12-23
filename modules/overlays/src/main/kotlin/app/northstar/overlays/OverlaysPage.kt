package app.northstar.overlays

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.northstar.core.overlay.OverlayKind
import app.northstar.core.overlay.OverlayPack
import app.northstar.ui.Button
import app.northstar.ui.Card
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.OutlinedButton
import app.northstar.ui.RaisedChip
import app.northstar.ui.TextButton
import app.northstar.ui.ToggleGrid
import app.northstar.ui.ToggleTile
import java.util.Locale

/**
 * Page of the module: which regions, dots, how strong, updates. The dialog that switches a region on says what is
 * missing in it and that it is no legal advice; sources and licenses are in "About" ([OverlaysModule.credits]).
 */
@Composable
internal fun OverlaysPage() {
    val m = OverlaysModule
    val regions by m.regions.collectAsState()
    val opacity by m.opacity.collectAsState()
    val trackDots by m.trackDots.collectAsState()
    val checking by m.checking.collectAsState()
    val message by m.message.collectAsState()
    var confirm by remember { mutableStateOf<Region?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val tiles = regions.map<Region, @Composable (Modifier) -> Unit> { r ->
            { mod ->
                ToggleTile(NorthstarIcons.Route, r.pack.region, status(r), r.shown || r.progress != null, mod) { on ->
                    if (on) confirm = r else m.show(r.pack.key, false)
                }
            }
        }
        ToggleGrid(*tiles.toTypedArray())
        regions.firstOrNull()?.let { LineLegend(it.pack) }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        val unused = regions.filter { !it.shown && it.progress == null }.sumOf { it.bytes }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { m.checkForUpdates() }, enabled = !checking, modifier = Modifier.weight(1f).height(52.dp)) {
                Text(if (checking) "Checking …" else "Check for updates")
            }
            if (unused > 0) OutlinedButton(onClick = { m.deleteUnused() }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Delete unused (${mb(unused)})") }
        }

        ToggleTile(
            NorthstarIcons.Route, "Dots on tracks", "Green dots where a track runs on a byway of a region that is on", trackDots,
            Modifier.fillMaxWidth(),
        ) { m.setTrackDots(it) }

        Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Overlay opacity", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (o in OverlaysModule.OPACITIES) RaisedChip("$o %", o == opacity, Modifier.weight(1f), height = 52.dp) { m.setOpacity(o) }
                }
            }
        }
        Hint("Lines and dots are no permission to ride: signs on site take precedence. No line or dot does not mean closed – ordinary roads are not in this data. Sources and gaps: About.")
    }

    confirm?.let { r ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${r.pack.title}: ${r.pack.region}") },
            text = { Text(warning(r.pack), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                Button(onClick = { confirm = null; m.show(r.pack.key, true) }) { Text(if (r.downloaded) "Show on map" else "Download (${mb(r.pack.bytes)})") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

private fun status(r: Region): String = when {
    r.progress != null -> "Downloading … ${r.progress} %"
    r.outdated -> "Newer data available"
    r.downloaded -> "Data: ${r.pack.dataDate}"
    else -> "Not downloaded · ${mb(r.pack.bytes)}"
}

private fun mb(bytes: Long) = String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)

@Composable
private fun LineLegend(p: OverlayPack) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(28.dp, 6.dp).background(Color(p.color), RoundedCornerShape(3.dp)).border(1.dp, Color.Black.copy(alpha = 0.6f), RoundedCornerShape(3.dp)))
        Text(p.lineLabel, style = MaterialTheme.typography.labelSmall)
    }
}

private fun warning(p: OverlayPack): String = when (p.kind) {
    OverlayKind.RIGHTS ->
        "Shows byways open to all traffic as published by the local authority (data of ${p.dataDate}). Not legal advice. Routes may be " +
            "closed or restricted by Traffic Regulation Orders. Signs on site and the Definitive Map take precedence."
    OverlayKind.NETWORK ->
        "Shows where roads and tracks are (data of ${p.dataDate}), not whether you may ride them. Private and closed roads are included. " +
            "Check signs and local rules."
} + if (p.note.isEmpty()) "" else "\n\n" + p.note
