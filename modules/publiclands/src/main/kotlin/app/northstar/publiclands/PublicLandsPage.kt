package app.northstar.publiclands

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.northstar.core.publiclands.LatLonBox
import app.northstar.core.publiclands.PublicLandLayer
import app.northstar.core.publiclands.PublicLandTiles
import app.northstar.core.units
import app.northstar.ui.Button
import app.northstar.ui.Card
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.OutlinedButton
import app.northstar.ui.RaisedChip
import app.northstar.ui.TextButton
import app.northstar.ui.ToggleGrid
import app.northstar.ui.ToggleTile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** Page of the module: which overlays, how strong, and the offline tiles (download, size, delete). */
@Composable
internal fun PublicLandsPage() {
    val m = PublicLandsModule
    val shown by m.shown.collectAsState()
    val opacity by m.opacity.collectAsState()
    val message by m.message.collectAsState()
    val changes by m.changes.collectAsState()
    val progress = m.progress?.collectAsState()?.value
    val scope = rememberCoroutineScope()

    // The visible map area changes behind the menu (riding, panning): look again every second
    var area by remember { mutableStateOf<LatLonBox?>(null) }
    LaunchedEffect(Unit) { while (true) { area = m.visibleArea(); delay(1000) } }

    val usage = remember { mutableStateMapOf<PublicLandLayer, Pair<Int, Long>>() }
    LaunchedEffect(changes, progress == null) { for (l in PublicLandLayer.entries) usage[l] = m.usage(l) }

    var confirm by remember { mutableStateOf<LatLonBox?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Hint("For riding in the USA: which Forest Service roads and trails are open to motor vehicles, and who manages the land. Download the tiles for an area at home – on the road the overlays come from the device.")

        ToggleGrid(
            { mod ->
                ToggleTile(
                    NorthstarIcons.Route, "Motor Vehicle Use Map", "USFS roads and trails open to motor vehicles (map zoom 11+)",
                    PublicLandLayer.MVUM in shown, mod,
                ) { m.show(PublicLandLayer.MVUM, it) }
            },
            { mod ->
                ToggleTile(
                    NorthstarIcons.Map, "BLM Surface Management", "Who manages the land: BLM, Forest Service, state … (map zoom 6+)",
                    PublicLandLayer.SMA in shown, mod, legend = { SmaLegend() },
                ) { m.show(PublicLandLayer.SMA, it) }
            },
        )

        // Large buttons side by side over the full width (gloves), like the other settings
        Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Overlay opacity", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in PublicLandsModule.OPACITIES) RaisedChip("$p %", p == opacity, Modifier.weight(1f), height = 52.dp, shape = RoundedCornerShape(14.dp)) { m.setOpacity(p) }
                }
                Text("How strongly the overlays cover the map below", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Offline tiles", style = MaterialTheme.typography.titleMedium)
                val a = area
                when {
                    progress != null -> {
                        val pct = if (progress.total > 0) progress.done * 100 / progress.total else 0
                        Text("Downloading … $pct % (${progress.done} of ${progress.total} tiles)", style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(
                            progress = { if (progress.total > 0) progress.done / progress.total.toFloat() else 0f },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                        )
                        OutlinedButton(onClick = { m.stopDownload() }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Stop download") }
                    }
                    a == null -> Hint("Open the map once with this module on – then the visible area can be downloaded here.")
                    !PublicLandTiles.touchesUs(a) -> Hint("The visible map area is outside the USA – the services only cover the United States.")
                    else -> {
                        val n = shown.sumOf { PublicLandTiles.count(it, a) }
                        val size = PublicLandTiles.sizeMeters(a)
                        Text(
                            "Visible area: about ${units.longDistance(size[0])} × ${units.longDistance(size[1])} · $n tiles",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (n > PublicLandTiles.MAX_TILES) Hint("Too large – zoom the map in (or switch one overlay off) and come back.")
                        Button(
                            onClick = { if (n > PublicLandTiles.WARN_TILES) confirm = a else m.startDownload(a) },
                            enabled = n in 1..PublicLandTiles.MAX_TILES,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text(if (n in 1..PublicLandTiles.MAX_TILES) "Download visible area (≈ ${mb(n * BYTES_PER_TILE)})" else "Download visible area") }
                    }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

                // What is on the device, per overlay, with its delete button
                for (l in PublicLandLayer.entries) {
                    val (count, bytes) = usage[l] ?: (0 to 0L)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Saved · ${l.title}: " + if (count == 0) "nothing on the device" else "$count tiles · ${mb(bytes)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                        if (count > 0 && progress == null) TextButton(onClick = { scope.launch { m.delete(l) } }) { Text("Delete") }
                    }
                }
            }
        }

        Hint("The Motor Vehicle Use Map of the ranger district is the legal reference: line styles show which vehicle classes may use a road or trail and in which season. Closures and fire restrictions are not in the overlay.")
        Hint("Internet is used only while a download runs (apps.fs.usda.gov, gis.blm.gov).")
        Hint("Sources: U.S. Forest Service, Motor Vehicle Use Map; Bureau of Land Management, Surface Management Agency – U.S. government works, public domain.")
    }

    confirm?.let { box ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Large download") },
            text = {
                val n = shown.sumOf { PublicLandTiles.count(it, box) }
                Text("$n tiles, roughly ${mb(n * BYTES_PER_TILE)} (more where there are many forest roads) – takes a few minutes, better on Wi-Fi. Download now?")
            },
            confirmButton = { Button(onClick = { confirm = null; m.startDownload(box) }) { Text("Download") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/** Colors of the BLM Surface Management map (the main agencies, approximate: the service only sends finished pictures). */
@Composable
private fun SmaLegend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((name, color) in SMA_COLORS) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(12.dp).background(Color(color), RoundedCornerShape(3.dp)).border(1.dp, Color.Black.copy(alpha = 0.25f), RoundedCornerShape(3.dp)))
                Text(name, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private val SMA_COLORS = listOf(
    "BLM" to 0xFFFEE67A,
    "Forest Service" to 0xFFCCEBC5,
    "Nat. Park" to 0xFFCAB4D6,
    "State" to 0xFFB3E3EE,
    "Tribal" to 0xFFFDB46C,
    "Defense" to 0xFFFBB4CE,
)

/** Average tile size seen around Moab (8.1 MB for 2,463 tiles), rounded up. */
private const val BYTES_PER_TILE = 4_000L

private fun mb(bytes: Long) = String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
