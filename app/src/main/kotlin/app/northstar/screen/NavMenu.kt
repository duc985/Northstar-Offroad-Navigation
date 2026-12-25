package app.northstar.screen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import app.northstar.BuildConfig
import app.northstar.data.TrackData
import app.northstar.data.TrackDataLoader
import app.northstar.download.MapDownloads
import app.northstar.core.nav.AlongTrackIndex
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NavigationEngine
import app.northstar.core.nav.RideTime
import app.northstar.core.nav.SurfaceClass
import app.northstar.location.NavService
import app.northstar.map.NorthstarMap
import app.northstar.map.MapStorage
import app.northstar.modules.Modules
import app.northstar.settings.Settings
import app.northstar.ui.MenuPage
import app.northstar.ui.SettingsSection
import app.northstar.ui.MenuSheet
import app.northstar.ui.SyncFolderUi
import app.northstar.ui.ModulesUi
import app.northstar.ui.TrackActions
import app.northstar.ui.TrackSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Whether the ☰ menu is open, its page and the open module page. Saveable: options that reload the map
 * (add/remove map, map size …) recreate the activity – the menu stays open where it was.
 */
@Stable
internal class MenuState(open: MutableState<Boolean>, page: MutableState<MenuPage>, module: MutableState<String?>, section: MutableState<SettingsSection?>) {
    var isOpen by open
        private set
    var page by page
    var openModule by module
    /** Section of the settings page to open at. */
    var section by section

    /** Opens the menu at [at]; ☰ opens the GPX page (settings are behind its gears and the Settings button). */
    fun show(at: MenuPage = MenuPage.TRACKS) { page = at; isOpen = true }
    /** Opens the settings page at [at] (a gear next to a panel or list). */
    fun showSettings(at: SettingsSection?) { section = at; page = MenuPage.SETTINGS; isOpen = true }
    /** Opens the page of the function [id] (shows its switch while it is off). */
    fun showModule(id: String) {
        // Remote, LoRa and US public lands live in the settings rail, not on a module page
        when (id) {
            app.northstar.ui.REMOTE_MODULE -> showSettings(SettingsSection.REMOTE)
            app.northstar.ui.GROUP_MODULE -> showSettings(SettingsSection.LORA)
            app.northstar.ui.PUBLIC_LANDS_MODULE -> showSettings(SettingsSection.MAP)
            else -> { openModule = id; page = MenuPage.MODULE; isOpen = true }
        }
    }
    fun close() { isOpen = false }
}

@Composable
internal fun rememberMenuState(): MenuState {
    val open = rememberSaveable { mutableStateOf(false) }
    val page = rememberSaveable { mutableStateOf(MenuPage.TRACKS) }
    val module = rememberSaveable { mutableStateOf<String?>(null) }
    val section = rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    return remember { MenuState(open, page, module, section) }
}

/** The ☰ menu wired to tracks, maps, downloads, settings and modules. */
@Composable
internal fun NavMenu(
    menu: MenuState,
    tracks: TrackController,
    camera: MapCamera,
    map: NorthstarMap,
    storage: MapStorage,
    settings: Settings,
    addMaps: () -> Unit,
    reload: () -> Unit,
    importGpx: (Uri) -> Unit,
    onFollow: (key: String?, reversed: Boolean) -> Unit,
    nav: NavState?,
    onStart: (key: String) -> Unit,
) {
    val context = LocalContext.current
    val pickGpx = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(importGpx) }
    val pickDem = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Some pickers don't offer lasting access – then the folder can't be used after a restart
            val ok = runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
            if (ok) { settings.demFolder = uri; reload() }
            else Toast.makeText(context, "This folder can't be used permanently – please choose it via the system file picker", Toast.LENGTH_LONG).show()
        }
    }
    // Synced folder (e.g. Google Drive via a sync app): synced each time the GPX page opens
    val folderSync = rememberFolderSync(tracks)
    val scope = rememberCoroutineScope()
    val pickSyncFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch { folderSync.choose(uri) }
    }
    LaunchedEffect(menu.isOpen, menu.page) {
        if (menu.isOpen && menu.page == MenuPage.TRACKS) folderSync.sync()
    }
    // Map list: queried from the content providers once in the background (adding or removing a map
    // recreates the screen anyway) – no "0 maps" flash when the menu opens
    val menuMaps by produceState(emptyList<MapStorage.MapEntry>()) {
        value = withContext(Dispatchers.IO) { storage.entries() }
    }
    val downloadUi = rememberDownloadUi(storage, menuMaps, settings.usgsElevation, reload)
    val enabledModules by Modules.enabled.collectAsState()

    // Map theme picker (Settings > Map), above the menu
    var choosingTheme by remember { mutableStateOf(false) }
    if (choosingTheme) ThemeDialog(settings, reload) { choosingTheme = false }
    if (!menu.isOpen) return
    // Finished ride recordings for the bottom of the GPX page (read again each time the page opens)
    var recordingsVersion by remember { mutableIntStateOf(0) }
    val recordings by produceState(emptyList<app.northstar.ui.RecordingItem>(), menu.page, tracks.entries, recordingsVersion) {
        value = withContext(Dispatchers.IO) {
            app.northstar.recording.TrackRecorder.list(context).map { f ->
                app.northstar.ui.RecordingItem(
                    f, app.northstar.recording.TrackRecorder.title(f),
                    runCatching { app.northstar.recording.TrackRecorder.lengthM(context, f) }.getOrNull(), f.lastModified(),
                )
            }
        }
    }
    val ownPoiFile = remember(tracks.entries) { folderSync.ownPoiFile }
    // "+ POI" on the GPX page: the search, a tap on a result adds it to "My POIs"
    var addingPoi by remember { mutableStateOf(false) }
    val poiSearch: @Composable () -> Unit = { if (addingPoi) SearchDialog(
        map, camera, nav?.fix?.let { org.mapsforge.core.model.LatLong(it.lat, it.lon) }, title = "Add POI",
        onPick = { place -> scope.launch { Toast.makeText(context, folderSync.addPoi(place), Toast.LENGTH_SHORT).show() } },
    ) { addingPoi = false } }
    MenuSheet(
        page = menu.page,
        onPage = { menu.page = it },
        onDismiss = { menu.close() },
        section = menu.section,
        onSettings = { menu.showSettings(it) },
        onTheme = { choosingTheme = true },
        entries = tracks.entries,
        hidden = tracks.hidden,
        activeKey = tracks.activeKey,
        tracks = TrackActions(
            onImport = { pickGpx.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "application/zip", "application/octet-stream")) },
            onToggle = { keys, visible -> tracks.setVisible(keys, visible) },
            onZoomTo = { b ->
                camera.lookElsewhere()
                map.resetRotation()
                map.zoomTo(b.minLat, b.minLon, b.maxLat, b.maxLon)
                menu.close()
            },
            onDelete = { entry, part -> tracks.delete(entry, part) },
            // "Start" asks first: navigate to the track's start, or follow it right away
            onFollow = { key -> if (key != null) { menu.close(); onStart(key) } else onFollow(null, false) },
            onReverse = { onFollow(tracks.activeKey, !tracks.activeReversed) },
            onSimulate = if (BuildConfig.DEBUG) { track ->
                NavService.simulate(context, track)
                camera.resumeFollow()
                menu.close()
            } else null,
            onInfo = { t ->
                // The followed track is analysed already; others are read from the map now (cancelled with the popup)
                tracks.trackData?.takeIf { it.track === t }?.let { summarize(it, false) }
                    ?: withContext(Dispatchers.IO) { summarize(TrackDataLoader.load(t, map.dataStore, map.dem) { ensureActive() }, false) }
            },
            onPoiInfo = { w ->
                val fix = nav?.fix
                app.northstar.ui.PoiFacts(
                    withContext(Dispatchers.IO) { app.northstar.search.SpotReader(map.dataStore).read(w.lat, w.lon) { ensureActive() } },
                    fix?.let { app.northstar.core.distanceMeters(app.northstar.core.GeoPoint(it.lat, it.lon), app.northstar.core.GeoPoint(w.lat, w.lon)) },
                )
            },
            onRename = { entry, title ->
                scope.launch { Toast.makeText(context, folderSync.rename(entry, title), Toast.LENGTH_SHORT).show() }
            },
            colors = tracks.colors,
            onColor = { key, color -> tracks.setColor(key, color) },
            sortByDate = tracks.sortByDate,
            onSortByDate = { tracks.changeSortByDate(it) },
            onAddPoi = { addingPoi = true },
            onShowPoi = { w ->
                camera.lookElsewhere()
                map.resetRotation()
                map.zoomTo(w.lat - 0.004, w.lon - 0.004, w.lat + 0.004, w.lon + 0.004)
                menu.close()
            },
            ownPoiFile = ownPoiFile,
            folders = folderSync.folders,
            poiColor = settings.poiColor,
            onPoiVisible = { entry, w, visible -> tracks.setPoiVisible(entry, w, visible) },
            onChangePoi = { entry, old, new -> scope.launch { Toast.makeText(context, folderSync.changePoi(entry, old, new), Toast.LENGTH_SHORT).show() } },
            onDeletePoi = { entry, w -> scope.launch { Toast.makeText(context, folderSync.removePoi(entry, w), Toast.LENGTH_SHORT).show() } },
            recordings = recordings,
            onAddRecording = { file ->
                scope.launch {
                    runCatching { tracks.add(file) }
                        .onSuccess { Toast.makeText(context, "Added to tracks", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, "Can't add: ${it.message?.take(60)}", Toast.LENGTH_LONG).show() }
                }
            },
            onRenameRecording = { file, title ->
                scope.launch {
                    Toast.makeText(context, folderSync.renameRecording(file, title), Toast.LENGTH_SHORT).show()
                    recordingsVersion++
                }
            },
            sync = SyncFolderUi(
                label = folderSync.label, status = folderSync.status, problem = folderSync.problem, busy = folderSync.busy,
                onChoose = { pickSyncFolder.launch(null) },
                onSync = { scope.launch { folderSync.sync() } },
            ),
        ),
        maps = menuMaps,
        onAddMaps = addMaps,
        onRemoveMap = { entry -> storage.remove(entry); MapDownloads(context).forget(entry.name); reload() },
        settings = settings,
        onReload = reload,
        onPickDem = { pickDem.launch(null) },
        downloads = downloadUi,
        modules = ModulesUi(
            all = Modules.all,
            enabled = enabledModules,
            host = Modules.host,
            openId = menu.openModule,
            onOpen = { menu.openModule = it },
            onToggle = { m, on -> Modules.setEnabled(m, on) },
        ),
    )
    poiSearch() // above the menu
}

/** Figures of a track for its ⓘ popup (direction of travel for the elevation chart). */
internal fun summarize(d: TrackData, reversed: Boolean): TrackSummary {
    val surface = d.surface?.let { s ->
        // Shares of the known surface (the unknown rest says nothing), tiny shares left out
        val known = s.summaryKm.filterKeys { it != SurfaceClass.UNKNOWN }
        val total = known.values.sum()
        if (total <= 0.0) emptyList()
        else SurfaceClass.entries.mapNotNull { c -> known[c]?.let { c to it / total }?.takeIf { it.second >= 0.01 } }
    }
    val e = d.elevation
    val profile = e?.elevations?.let { all ->
        val n = minOf(48, all.size)
        List(n) { i -> all[(i.toLong() * (all.size - 1) / (n - 1).coerceAtLeast(1)).toInt()] }.let { if (reversed) it.reversed() else it }
    }
    return TrackSummary(
        surface = surface,
        // The profile only holds plausible elevations; finite here also keeps the tile's rounding safe
        upM = e?.let { if (reversed) it.totalDownM else it.totalUpM }?.takeIf { it.isFinite() },
        downM = e?.let { if (reversed) it.totalUpM else it.totalDownM }?.takeIf { it.isFinite() },
        maxM = e?.maxM?.takeIf { it.isFinite() },
        profile = profile,
        // Same reach as "next fuel" while riding (the map is read in wider tiles than that)
        fuelCount = AlongTrackIndex(d.track, d.fuel, NavigationEngine.FUEL_OFFSET_M, { it.lat }, { it.lon }).onTrack.size,
        rideHours = RideTime.hours(d.track.lengthMeters / 1000, d.surface?.summaryKm),
        climbEstimated = d.elevationFromDem,
        progress = d.surface?.progress,
    )
}
