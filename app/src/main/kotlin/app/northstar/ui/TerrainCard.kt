package app.northstar.ui

import androidx.compose.ui.focus.focusRequester
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.northstar.core.download.TerrainTiles
import app.northstar.map.MapStorage
import app.northstar.map.TerrainUsage
import app.northstar.settings.Settings

/** Job name of "Download elevation data for all maps" (shown as "Elevation data all maps"). */
private const val ALL_MAPS = "all maps"

/**
 * Terrain section of "Maps & terrain": one button that loads the elevation data of every installed map (with
 * progress), what each map has, and – as an advanced option – an own folder with *.hgt files instead.
 */
@Composable
internal fun TerrainSection(
    maps: List<MapStorage.MapEntry>,
    settings: Settings,
    downloads: DownloadUi,
    onReload: () -> Unit,
    onPickDem: () -> Unit,
) {
    val note = MaterialTheme.colorScheme.onSurfaceVariant
    val ownFolder = settings.demFolder
    SectionTitle("Hillshading & elevation")
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(NorthstarIcons.Terrain, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("Elevation data", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Needed for hillshading and the elevation profile · free data (SRTM and others), up to 9 MB per 1° tile",
                        style = MaterialTheme.typography.bodySmall, color = note,
                    )
                }
            }
            if (ownFolder == null) UsgsSwitch(maps, settings)
            Spacer(Modifier.height(12.dp))
            if (ownFolder != null) {
                Text("Your own folder is used (see below) – downloaded data is ignored.", style = MaterialTheme.typography.bodyMedium)
            } else {
                AllMapsButton(maps, downloads)
            }
        }
        if (ownFolder == null && maps.any { it.bounds != null }) TerrainByMap(maps, downloads)
    }

    SectionTitle("Advanced")
    Card {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(NorthstarIcons.Terrain, null, tint = note)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Own elevation folder", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (ownFolder != null) readablePath(ownFolder)
                    else "Optional: a folder with your own *.hgt files (e.g. from viewfinderpanoramas.org) instead of the download",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ownFolder != null) MaterialTheme.colorScheme.primary else note,
                )
            }
            if (ownFolder != null) TextButton(onClick = { settings.demFolder = null; onReload() }) { Text("Reset") }
            TextButton(onClick = onPickDem) { Text(if (ownFolder != null) "Change" else "Choose folder") }
        }
    }
}

/** "Download elevation data for all maps" – or its progress, or "all maps have elevation data". */
@Composable
private fun AllMapsButton(maps: List<MapStorage.MapEntry>, d: DownloadUi) {
    val needed = remember(maps, d.usgs) { maps.mapNotNull { it.bounds }.flatMap { d.terrainNeeded(it) }.distinct() }
    val missing = d.terrainMissing(needed)
    val job = d.job("dem:$ALL_MAPS")
    when {
        job != null && job.active -> Column {
            Text(
                if (job.total > 0) "Downloading tile ${job.done} of ${job.total} …" else "Starting download …",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            if (job.total > 0) LinearProgressIndicator({ job.done.toFloat() / job.total }, Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        needed.isEmpty() -> Text("Install a map first – the elevation data follows its area.", style = MaterialTheme.typography.bodyMedium)
        missing.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✓ All maps have elevation data", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            var confirm by remember { mutableStateOf(false) }
            val frame = rememberQuestionFrame(confirm) { confirm = false }
            if (confirm) DangerButton("Delete ${mb(d.terrainBytes)}", Modifier.focusRequester(frame.no)) { confirm = false; d.onDeleteTerrain() }
            else IconButton(onClick = { confirm = true }, modifier = Modifier.focusRequester(frame.asked)) { Icon(NorthstarIcons.Delete, "Delete elevation data", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        else -> Button(
            onClick = { d.onDownload(d.terrainRequest(ALL_MAPS, missing)) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Icon(NorthstarIcons.Terrain, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text("Download elevation data for all maps · up to ${mb(d.terrainEstimate(missing))}")
        }
    }
}

/** Which map the downloaded elevation tiles belong to – and the ones no map uses any more (deletable). */
@Composable
private fun TerrainByMap(maps: List<MapStorage.MapEntry>, downloads: DownloadUi) {
    val usage = remember(maps, downloads.terrainSizes, downloads.usgs, downloads.usgsStored) {
        TerrainUsage(
            maps.mapNotNull { m -> m.bounds?.let { b -> mapTitle(m) to downloads.terrainNeeded(b) } },
            downloads.terrainSizes,
            downloads.usgsStored,
        )
    }
    val note = MaterialTheme.colorScheme.onSurfaceVariant
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.padding(start = 54.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
        for (u in usage.perMap) Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(u.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(
                when (u.have) {
                    0 -> "not downloaded"
                    u.needed -> "✓ ${plural(u.have, "tile")} · ${mb(u.bytes)}"
                    else -> "${u.have} of ${u.needed} tiles · ${mb(u.bytes)}"
                } + if (u.usgs > 0) " · ${u.usgs} USGS" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (u.have == u.needed) MaterialTheme.colorScheme.primary else note,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp),
            )
        }
        if (usage.unused.isNotEmpty()) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Not used by any map", style = MaterialTheme.typography.bodyMedium)
                Text("${plural(usage.unused.size, "tile")} · ${mb(usage.unused.values.sum())}", style = MaterialTheme.typography.bodySmall, color = note)
            }
            var confirm by remember { mutableStateOf(false) }
            val frame = rememberQuestionFrame(confirm) { confirm = false }
            if (confirm) DangerButton("Delete", Modifier.focusRequester(frame.no)) { confirm = false; downloads.onDeleteTerrainTiles(usage.unused.keys) }
            else IconButton(onClick = { confirm = true }, modifier = Modifier.focusRequester(frame.asked)) { Icon(NorthstarIcons.Delete, "Delete elevation data", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/**
 * "USGS 3DEP for the USA" – only where it matters: a map reaches into the USA, or the switch is already on.
 * Off: SRTM everywhere (as before). Already downloaded 3DEP tiles stay when it is switched off.
 */
@Composable
private fun UsgsSwitch(maps: List<MapStorage.MapEntry>, settings: Settings) {
    val inUsa = remember(maps) { maps.mapNotNull { it.bounds }.any { b -> TerrainTiles.forBounds(b).any(TerrainTiles::wantsUsgs) } }
    if (!inUsa && !settings.usgsElevation) return
    Spacer(Modifier.height(12.dp))
    ToggleTile(
        NorthstarIcons.Terrain, "USGS 3DEP for the USA",
        "Bare-earth elevation from lidar for US tiles (no trees, no gaps) · up to 60 MB per tile",
        settings.usgsElevation, Modifier.fillMaxWidth(),
    ) { settings.usgsElevation = it }
}

internal fun mapTitle(map: MapStorage.MapEntry) = map.name.removeSuffix(".map").removeSuffix("_oam.osm").replace('_', ' ')

/** A picked folder as people know it: "Internal storage › Download/hgt" instead of a content:// address. */
private fun readablePath(tree: Uri): String {
    val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
    val volume = id.substringBefore(':')
    val path = id.substringAfter(':', "")
    val where = if (volume == "primary") "Internal storage" else "SD card $volume"
    return if (path.isEmpty()) where else "$where › $path"
}
