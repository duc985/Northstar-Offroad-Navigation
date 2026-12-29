package app.northstar.screen

import android.app.Activity
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import app.northstar.ui.NorthstarDarkTheme
import app.northstar.core.isNight
import app.northstar.gpx.GpxRepository
import app.northstar.location.LocationHub
import app.northstar.map.NorthstarMap
import app.northstar.map.OverviewMap
import app.northstar.map.MapLook
import app.northstar.map.MapStorage
import app.northstar.map.Terrain
import app.northstar.map.MapTheme
import app.northstar.map.ThemeLoader
import app.northstar.module.StatusChip
import app.northstar.module.storageReady
import app.northstar.modules.Modules
import app.northstar.routing.RouteNavigator
import app.northstar.routing.TrackDetour
import app.northstar.settings.NightMode
import app.northstar.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/** Opens the map files and shows the navigation screen – also without any map (maps come from the menu's download page). */
@Composable
internal fun MapScreen(incomingGpx: MutableState<Uri?>) {
    val context = LocalContext.current
    // Opened right after the device's start the shared storage with the maps can still be missing: wait for it
    val storageThere by produceState(context.storageReady()) { while (!value) { delay(250); value = withContext(Dispatchers.IO) { context.storageReady() } } }
    if (storageThere) MapScreen(remember { MapStorage(context) }, incomingGpx)
    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Waiting for the device's storage …", fontSize = 20.sp) }
}

@Composable
private fun MapScreen(storage: MapStorage, incomingGpx: MutableState<Uri?>) {
    val context = LocalContext.current

    // Open the map files in the background (several GB, header reading takes a moment)
    var maps by remember { mutableStateOf<MapStorage.OpenMaps?>(null) }
    LaunchedEffect(Unit) { storage.openInBackground { maps = it } }
    DisposableEffect(maps) { val m = maps; onDispose { m?.close() } }

    // Add maps, then recreate the activity so the map is reloaded
    val pickMaps = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val (ok, bad) = storage.add(uris)
        if (bad.isNotEmpty()) Toast.makeText(context, "Not usable as map (no Mapsforge file or no lasting access): ${bad.joinToString()}", Toast.LENGTH_LONG).show()
        if (ok.isNotEmpty()) (context as Activity).recreate()
    }
    val addMaps = { pickMaps.launch(arrayOf("application/octet-stream", "*/*")) }

    val m = maps
    when {
        m == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // Mostly done in a moment: then no text that only flashes up
            val slow by produceState(false) { delay(500); value = true }
            if (slow) Text("Loading maps …", fontSize = 20.sp)
        }
        else -> NavigationScreen(m, storage, addMaps, incomingGpx)
    }
}

/**
 * The map with everything on it. Composes the parts: camera ([MapCamera]), tracks ([TrackController]),
 * GPS ([GpsStatus]), modules, overlays, dialogs and the menu – each in its own file.
 */
@Composable
private fun NavigationScreen(maps: MapStorage.OpenMaps, storage: MapStorage, addMaps: () -> Unit, incomingGpx: MutableState<Uri?>) {
    val context = LocalContext.current
    val activity = context as Activity
    val settings = remember { Settings(context) }
    app.northstar.settings.ApplyScreenOrientation(activity as androidx.activity.ComponentActivity, settings)
    val look = remember { MapLook(settings.mapScale, settings.labelScale, Terrain.folder(context, settings.demFolder), settings.hiddenMapPois, settings.mapTheme, storage.overviewFile(), settings.poiSize) }
    val map = remember(maps) { NorthstarMap(context, maps.stores, ThemeLoader.load(context, look.theme), look) }
    val camera = remember(map) { MapCamera(context, map, settings) }
    DisposableEffect(map) {
        app.northstar.routing.StopFinder.store = map.dataStore
        onDispose {
            if (app.northstar.routing.StopFinder.store === map.dataStore) app.northstar.routing.StopFinder.store = null
            camera.rememberPosition()
            map.destroy()
        }
    }
    val reload = { activity.recreate() }

    val tracks = remember { TrackController(GpxRepository(context)) }
    val dock = remember { DockState(showAtStart = !settings.dashboard) }
    val dialogs = remember { MapDialogs() }
    val menu = rememberMenuState()
    val state by LocationHub.state.collectAsState()
    // Another track was just chosen: nothing measured on the one before
    val nav = remember(state, tracks.activeTrack, tracks.activeReversed) { state?.on(tracks.activeTrack, tracks.activeReversed) }
    val simulating by LocationHub.simulating.collectAsState()
    /** Track whose "Start" was tapped: the start dialog is open. */
    var startKey by remember { mutableStateOf<String?>(null) }

    /** Follow a track (null = stop); following one also brings the map back to the position. */
    fun follow(key: String?, reversed: Boolean) {
        tracks.follow(key, reversed)
        // Back on the track, or on another one: the way back is not needed any more
        if (key != null && key != RouteNavigator.KEY) TrackDetour.forget()
        if (key != null) camera.resumeFollow()
    }

    MapCameraEffects(camera, map, settings)
    SideEffect { camera.menuOpen = menu.isOpen || startKey != null || dialogs.infoOpen }
    val savePoi = rememberPoiSaver(tracks)
    val markWaypoint = rememberWaypointMarker(savePoi)
    val frame = remember { RemoteFrame() }
    RemoteSync(camera, map, settings, dialogs, tracks, frame, markWaypoint)
    TrackSync(tracks, map, look, settings, nav)
    RouteSync(tracks, ::follow)
    TrackDetourSync(tracks)
    val moduleChips = moduleSync(map, tracks, ::follow)
    val gps = rememberGpsStatus(map, camera, followingTrack = tracks.activeKey != null)
    app.northstar.obd.ObdSync(settings)
    val overview = rememberOverviewMap(settings, storage, tracks, nav)
    NightModeSync(map, overview, settings, gps)

    val importGpx = rememberGpxImport(tracks) { camera.showArea(it) }
    LaunchedEffect(incomingGpx.value) {
        incomingGpx.value?.let { importGpx(it); incomingGpx.value = null }
    }

    NorthstarDarkTheme(highContrast = settings.highContrast, accent = settings.accent, style = settings.uiStyle) {
        FrameParking(frame)
        // The status line in its strip at the top, everything else below it
        CompositionLocalProvider(LocalRemoteFrame provides frame) { TopStatusBar(gps, nav, moduleChips, settings) {
            MapOverlays(
                map, nav, gps, settings, camera, tracks, dock, overview, settings.showStatusLine || moduleChips.isNotEmpty(), simulating,
                onMenu = { menu.show() },
                onMenuAt = { menu.show(it) },
                onSettingsAt = { menu.showSettings(it) },
                onOpenModule = { menu.showModule(it) },
                onReload = reload,
                onFollow = ::follow,
                onPoint = { dialogs.openCenter(map) },
                pointOpen = dialogs.location != null,
                onFuel = { dialogs.place = it.asPlace() },
                onWaysBack = { dialogs.waysBack = true },
                onForgetWay = { dialogs.forgetWay = true },
            )
            MapDialogsHost(
                dialogs, map, dock, nav, tracks, camera, onOpenModule = { menu.showModule(it) }, savePoi = savePoi,
                onStart = { startKey = it }, onFollow = ::follow,
            )
            NavMenu(menu, tracks, camera, map, storage, settings, addMaps, reload, importGpx, onFollow = ::follow, nav = nav) { startKey = it }
            startKey?.let { key -> TrackStartDialog(key, tracks, ::follow, onOpenModule = { menu.showModule(it) }) { startKey = null } }
            RouteReadyDialog(tracks)
        } }
    }
}

/** Modules on the map: their overlays, redraw requests, tracks they add, replayed rides. Returns their status line markers. */
@Composable
private fun moduleSync(map: NorthstarMap, tracks: TrackController, follow: (key: String?, reversed: Boolean) -> Unit): List<StatusChip> {
    val enabled by Modules.enabled.collectAsState()
    LaunchedEffect(enabled) { map.tracks.setOverlays(enabled.mapNotNull { it.mapOverlay }, enabled.mapNotNull { it.trackOverlay }) }
    DisposableEffect(map) {
        Modules.host.mapRedraw = { map.tracks.requestRedraw() }
        onDispose { Modules.host.mapRedraw = null }
    }
    val tracksAdded by Modules.host.tracksChanged.collectAsState()
    LaunchedEffect(tracksAdded) { if (tracksAdded > 0) tracks.reload() }
    ReplaySync(tracks, follow)
    val chips by Modules.statusChips.collectAsState(emptyList())
    return chips
}

/**
 * A replayed ride (ride log) follows the tracks that were followed on the road – taken from the track list
 * by their coordinates, or added from the log's copy. Afterwards the track followed before comes back.
 */
@Composable
private fun ReplaySync(tracks: TrackController, follow: (key: String?, reversed: Boolean) -> Unit) {
    val context = LocalContext.current
    val host = Modules.host
    val request by host.followRequest.collectAsState()
    val replaying by LocationHub.replayingRide.collectAsState()
    LaunchedEffect(request) {
        val req = request ?: return@LaunchedEffect
        val step = req.step
        if (!replaying) return@LaunchedEffect
        if (host.beforeReplay == null) host.beforeReplay = tracks.activeKey to tracks.activeReversed
        val fp = step.fingerprint
        if (fp == null) { follow(null, false); return@LaunchedEffect }
        var key = tracks.keyOf(fp)
        val gpx = step.gpx
        if (key == null && gpx != null && gpx.isFile) {
            runCatching { tracks.add(gpx) }.onFailure { Log.w("Northstar", "replay: adding track copy failed", it) }
            key = tracks.keyOf(fp)
        }
        if (key != null) follow(key, step.reversed)
        else {
            req.missing = true
            Toast.makeText(context, "Replay: the track of this ride is missing", Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(replaying) {
        if (replaying) return@LaunchedEffect
        host.replayEnded()
        host.beforeReplay?.let { (key, reversed) -> host.beforeReplay = null; follow(key, reversed) }
    }
}

/** Night mode (on/off/automatic by sunrise-sunset at the current position) and high contrast – without recomposing the screen. */
@Composable
private fun NightModeSync(map: NorthstarMap, overview: OverviewMap?, settings: Settings, gps: GpsStatus) {
    LaunchedEffect(map, overview) {
        snapshotFlow {
            val night = when (settings.nightMode) {
                NightMode.ON -> true
                NightMode.OFF -> false
                NightMode.AUTO -> {
                    val now = gps.nowMs // re-checked every second
                    val fix = LocationHub.state.value?.fix
                    val (lat, lon) = fix?.let { it.lat to it.lon } ?: map.center.let { it.latitude to it.longitude }
                    isNight(lat, lon, now)
                }
            }
            night to settings.highContrast
        }.distinctUntilChanged().collect { (night, contrast) ->
            map.setLook(night, contrast)
            overview?.setLook(night, contrast)
        }
    }
}
