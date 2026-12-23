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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.northstar.ui.ToggleTile

/** Page of the module: which packs, how strong, what the lines mean and where they come from. */
@Composable
internal fun OverlaysPage() {
    val m = OverlaysModule
    val packs by m.packs.collectAsState()
    val shown by m.shown.collectAsState()
    val opacity by m.opacity.collectAsState()
    val trackDots by m.trackDots.collectAsState()
    val message by m.message.collectAsState()
    var confirm by remember { mutableStateOf<OverlayPack?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The same warning for every pack: once at the top, each pack only adds what is special about it
        for (kind in packs.map { it.kind }.distinct()) Hint(warning(kind))
        for (p in packs) {
            ToggleTile(
                NorthstarIcons.Route, "${p.title}: ${p.region}", "Data: ${p.dataDate} · map zoom ${p.minZoom}+", p.key in shown,
                Modifier.fillMaxWidth(), legend = { LineLegend(p) },
            ) { on -> if (on) confirm = p else m.show(p, false) }
            if (p.note.isNotEmpty()) Hint(p.note)
            if (p.demo.size > 1) {
                OutlinedButton(onClick = { m.startDemo(p) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Simulated ride in ${p.region}") }
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        if (packs.any { it.kind == OverlayKind.RIGHTS }) {
            ToggleTile(
                NorthstarIcons.Route, "Dots on tracks", "Green dots where a track runs on a byway shown on the map", trackDots,
                Modifier.fillMaxWidth(),
            ) { m.setTrackDots(it) }
            Hint("No dots does not mean closed: ordinary roads are not in this data. Dots are no permission, signs on site take precedence.")
        }

        Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Overlay opacity", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (o in OverlaysModule.OPACITIES) RaisedChip("$o %", o == opacity, Modifier.weight(1f), height = 52.dp) { m.setOpacity(o) }
                }
            }
        }
        for (p in packs) Hint("${p.region}: ${p.source}. ${p.attribution} License: ${p.license}.")
    }

    confirm?.let { p ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${p.title}: ${p.region}") },
            text = { Text(warning(p)) },
            confirmButton = { Button(onClick = { confirm = null; m.show(p, true) }) { Text("Show on map") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LineLegend(p: OverlayPack) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(28.dp, 6.dp).background(Color(p.color), RoundedCornerShape(3.dp)).border(1.dp, Color.Black.copy(alpha = 0.6f), RoundedCornerShape(3.dp)))
        Text(p.lineLabel, style = MaterialTheme.typography.labelSmall)
    }
}

private fun warning(p: OverlayPack): String = listOf(warning(p.kind), p.note).filter { it.isNotEmpty() }.joinToString(" ")

private fun warning(kind: OverlayKind): String = when (kind) {
    OverlayKind.RIGHTS ->
        "Shows byways open to all traffic as published by the local authority on the date above. Not legal advice. Routes may be closed " +
            "or restricted by Traffic Regulation Orders. Signs on site and the Definitive Map take precedence."
    OverlayKind.NETWORK ->
        "Shows where roads and tracks are, not whether you may ride them. Private and closed roads are included. Check signs and local rules."
}
