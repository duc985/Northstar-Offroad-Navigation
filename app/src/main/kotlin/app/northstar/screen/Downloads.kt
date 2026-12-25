package app.northstar.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import app.northstar.ui.Button
import androidx.compose.material3.MaterialTheme
import app.northstar.ui.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.download.DownloadHub
import app.northstar.download.DownloadRequest
import app.northstar.download.DownloadService
import app.northstar.download.MapDownloads
import app.northstar.map.MapStorage
import app.northstar.map.Terrain
import app.northstar.ui.CatalogState
import app.northstar.ui.DownloadSheet
import app.northstar.ui.DownloadUi
import app.northstar.ui.catalogKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Welcome screen without any map: download one or add a map file. */
@Composable
internal fun NoMapsHint(onAddMaps: () -> Unit, downloads: DownloadUi) {
    var showDownload by rememberSaveable { mutableStateOf(false) }
    if (showDownload) DownloadSheet(downloads) { showDownload = false }
    Column(
        modifier = Modifier.safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Welcome to Northstar", style = MaterialTheme.typography.headlineMedium)
        Text("The offline map needs at least one OpenAndroMaps map. Download a region here – or add a *.map file you already have.")
        Button(onClick = { showDownload = true }, modifier = Modifier.size(width = 280.dp, height = 64.dp)) { Text("Download maps", fontSize = 20.sp) }
        OutlinedButton(onClick = onAddMaps, modifier = Modifier.size(width = 280.dp, height = 56.dp)) { Text("Add map file", fontSize = 18.sp) }
        Text(
            "Map data © OpenStreetMap contributors · Maps OpenAndroMaps (CC BY-NC-ND 4.0) · Map theme Elevate by Tobias Kühn",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * Download state and actions for the menu (and the welcome screen). A finished download reloads the
 * map screen (new map file / hillshading).
 */
@Composable
internal fun rememberDownloadUi(storage: MapStorage, maps: List<MapStorage.MapEntry>, usgs: Boolean, reload: () -> Unit): DownloadUi {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val jobs by DownloadHub.jobs.collectAsState()
    val catalog = remember { CatalogState(scope) }
    val mapDownloads = remember { MapDownloads(context) }
    val installedCount by DownloadHub.installed.collectAsState()
    val installedAtStart = remember { DownloadHub.installed.value }
    // Reload once everything queued is done – not after each map (the list would jump under the finger)
    // and without waiting for the routing files: they can take longer than the map, which is ready to use
    val anyActive = jobs.any { it.active && it.request !is DownloadRequest.Companion }
    LaunchedEffect(installedCount, anyActive) { if (installedCount > installedAtStart && !anyActive) reload() }
    var terrainVersion by remember { mutableIntStateOf(0) }
    val terrain by produceState(emptyMap<String, Long>(), installedCount, terrainVersion) {
        value = withContext(Dispatchers.IO) { Terrain.downloaded(context).mapValues { it.value.length() } }
    }
    // 3DEP tiles: converted ones, and those 3DEP has no data for (then SRTM)
    val usgsState by produceState(emptySet<String>() to emptySet<String>(), installedCount, terrainVersion, jobs) {
        value = withContext(Dispatchers.IO) { Terrain.usgsDone(context) to Terrain.usgsStored(context) }
    }
    // Partial downloads – refreshed whenever the job list changes (cancel/finish) or something was deleted
    var partialsVersion by remember { mutableIntStateOf(0) }
    val partials by produceState(emptyMap<String, Long>(), jobs, partialsVersion) {
        value = withContext(Dispatchers.IO) {
            DownloadService.cleanUpOldPartials(context)
            DownloadService.partials(context)
        }
    }
    // Overview map (raster, low zoom levels): installed file and partial downloads
    var overviewVersion by remember { mutableIntStateOf(0) }
    val overview by produceState<File?>(null, installedCount, overviewVersion) {
        value = withContext(Dispatchers.IO) { storage.overviewFile() }
    }
    val overviewPartials by produceState(emptyMap<String, Long>(), jobs) {
        value = withContext(Dispatchers.IO) {
            DownloadService.partialDir(context).listFiles { f -> f.name.endsWith(".mbtiles.part") }.orEmpty()
                .associate { it.name.removeSuffix(".part") to it.length() }
        }
    }
    val installedMaps = remember(maps) {
        val records = mapDownloads.installed().associateBy { it.fileName }
        maps.filter { it.uri == null }.associate { m ->
            catalogKey(m.name) to (records[m.name]?.modifiedMs ?: File(storage.mapsDir, m.name).lastModified())
        }
    }
    val companion = rememberCompanionUi(maps, jobs)
    return DownloadUi(
        jobs = jobs, catalog = catalog, installed = installedMaps,
        terrainSizes = terrain,
        usgs = usgs,
        usgsDone = usgsState.first,
        usgsStored = usgsState.second,
        partials = partials,
        onDeletePartial = { key -> scope.launch { withContext(Dispatchers.IO) { DownloadService.deletePartial(context, key) }; partialsVersion++ } },
        onDownload = { DownloadService.enqueue(context, it) },
        onCancel = { DownloadService.cancel(context, it) },
        onClearFinished = { DownloadHub.clearFinished() },
        onDeleteTerrain = {
            scope.launch {
                withContext(Dispatchers.IO) { Terrain.downloadDir(context).listFiles()?.forEach { it.deleteRecursively() } }
                terrainVersion++
                reload()
            }
        },
        onDeleteTerrainTiles = { names ->
            scope.launch {
                withContext(Dispatchers.IO) { Terrain.downloaded(context).filterKeys { it in names }.values.forEach { it.delete() } }
                terrainVersion++
                reload()
            }
        },
        companion = companion,
        overview = overview,
        overviewPartials = overviewPartials,
        onRemoveOverview = {
            scope.launch {
                withContext(Dispatchers.IO) { storage.removeOverview() }
                overviewVersion++
                reload()
            }
        },
    )
}
