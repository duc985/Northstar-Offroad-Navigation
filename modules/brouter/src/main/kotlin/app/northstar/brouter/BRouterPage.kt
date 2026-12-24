package app.northstar.brouter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.northstar.core.route.RoutingRegions
import app.northstar.core.route.RoutingTiles
import app.northstar.ui.Button
import app.northstar.ui.Card
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.OutlinedButton
import app.northstar.ui.TextButton
import app.northstar.ui.ToggleTile
import java.text.DateFormat
import java.util.Date

/** What the rider is about to download: a title and the files to choose from. */
private class Choice(val title: String, val tiles: List<String>)

/** Page of the module: routing files by country, for the map area or missing for the last route; what is on the device. */
@Composable
internal fun BRouterPage() {
    val m = BRouterModule
    val regions = m.regions.collectAsState().value ?: return
    val files by m.files.collectAsState()
    val queue by m.queue.collectAsState()
    val missing by m.missing.collectAsState()
    val message by m.message.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var choice by remember { mutableStateOf<Choice?>(null) }
    var deleting by remember { mutableStateOf<Segment?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Hint("Routes are computed on this device – no internet needed while riding. Only the routing files have to be downloaded once, best over Wi-Fi.")
        if (missing.isNotEmpty() && queue.isEmpty()) Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Missing for your last route", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { m.download(missing) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Download ${count(missing.size)} (${size(regions.mb(missing))})")
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { note = null; picking = true }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Choose a country") }
            OutlinedButton(
                onClick = {
                    val t = m.filesForMap()
                    note = if (t.isEmpty()) "Move the map to your area and zoom in, then come back here." else null
                    if (t.isNotEmpty()) choice = Choice("Map area", t)
                },
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text("Files for the map area") }
        }
        (note ?: message)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        queue.firstOrNull()?.let { (name, percent) ->
            Card {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (percent < 100) "Downloading … $percent %" else "Checking the file …", style = MaterialTheme.typography.titleMedium)
                    Text(
                        label(name, regions) + if (queue.size > 1) " · ${count(queue.size - 1)} waiting" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { m.stop() }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Stop") }
                }
            }
        }

        if (files.isEmpty()) Hint("No routing files on this device yet.")
        for (f in files) Card {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label(f.name, regions), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${size((f.bytes / 1_000_000).toInt())} · ${DateFormat.getDateInstance().format(Date(f.downloadedMs))} · ${RoutingTiles.area(f.name)}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { deleting = f }) { Text("Delete") }
            }
        }
        if (files.isNotEmpty() && queue.isEmpty()) {
            OutlinedButton(onClick = { choice = Choice("Download again", files.map { it.name }) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Update routing files")
            }
        }
        Hint("Profiles: \"Road\" prefers small paved roads and avoids motorways; \"Offroad\" prefers tracks and unpaved roads where motor vehicles may go (tracks without signs count as open – check local rules).")
        Hint("\"Avoid motorways\" and \"Avoid toll roads\" (in the profile menu at Navigate) keep the route off them unless there is no sensible other way. Toll roads are known from OpenStreetMap (toll=yes); vignette motorways count as motorways.")
        Hint("Routing: BRouter (MIT License, BRouter contributors), routing files from brouter.de, map data © OpenStreetMap contributors (ODbL).")
    }

    if (picking) RegionPicker(regions, onDismiss = { picking = false }) { picking = false; choice = Choice(it.name, it.tiles) }
    choice?.let { c -> ChoiceDialog(c, regions, files.map { it.name }.toSet(), onDismiss = { choice = null }) { choice = null; m.download(it) } }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this routing file?") },
            text = { Text("${label(f.name, regions)}\n${RoutingTiles.area(f.name)}") },
            confirmButton = { Button(onClick = { deleting = null; m.delete(f.name) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RegionPicker(regions: RoutingRegions, onDismiss: () -> Unit, onPick: (RoutingRegions.Region) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a country") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it.take(40) }, label = { Text("Country or US state") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(regions.search(text), key = { it.name }) { r ->
                        TextButton(onClick = { onPick(r) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(r.name, Modifier.weight(1f)); Text(size(regions.mb(r.tiles)))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The files of a country: all that are not on the device are chosen; a large country can be cut down to the area needed. */
@Composable
private fun ChoiceDialog(c: Choice, regions: RoutingRegions, there: Set<String>, onDismiss: () -> Unit, onDownload: (Set<String>) -> Unit) {
    var chosen by remember(c) { mutableStateOf((c.tiles - there).ifEmpty { c.tiles }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(c.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in c.tiles) {
                    val state = if (t in there) " · on this device" else ""
                    ToggleTile(NorthstarIcons.Map, RoutingTiles.area(t), "${size(regions.mb(t))} · ${regions.places(t)}$state", t in chosen, Modifier.fillMaxWidth()) { on ->
                        chosen = if (on) chosen + t else chosen - t
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onDownload(chosen) }, enabled = chosen.isNotEmpty()) { Text("Download (${size(regions.mb(chosen))})") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun label(tile: String, regions: RoutingRegions) = regions.places(tile).ifEmpty { RoutingTiles.area(tile) }
private fun count(n: Int) = if (n == 1) "1 file" else "$n files"
private fun size(mb: Int) = if (mb >= 1000) String.format(java.util.Locale.US, "%.1f GB", mb / 1000.0) else "$mb MB"
