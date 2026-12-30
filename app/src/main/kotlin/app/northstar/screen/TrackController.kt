package app.northstar.screen

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.northstar.core.gpx.BoundingBox
import app.northstar.core.gpx.GpxPart
import app.northstar.core.gpx.PoiVisibility
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.Waypoint
import app.northstar.core.nav.NavState
import app.northstar.core.ridelog.RideLogFormat
import app.northstar.data.TrackData
import app.northstar.data.TrackDataLoader
import app.northstar.gpx.GpxRepository
import app.northstar.location.Navigation
import app.northstar.map.NorthstarMap
import app.northstar.map.MapLook
import app.northstar.map.TracksLayer
import app.northstar.routing.RouteNavigator
import app.northstar.routing.TrackDetour
import app.northstar.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The stage after a finished one, in the direction ridden so far. */
internal class StageAfter(val key: String, val name: String, val reversed: Boolean)

/** The imported GPX files, which tracks are hidden, and the followed (active) track with its map data. */
@Stable
internal class TrackController(private val repo: GpxRepository) {
    var entries by mutableStateOf<List<GpxRepository.Entry>>(emptyList())
        private set
    var hidden by mutableStateOf(repo.hiddenKeys())
        private set
    /** Colors the rider chose for single tracks (track key → color); the others follow Settings › Tracks. */
    var colors by mutableStateOf(repo.chosenColors())
        private set
    var activeKey by mutableStateOf(repo.activeKey)
        private set
    var activeReversed by mutableStateOf(repo.activeReversed)
        private set
    /** List order on the GPX page: newest first instead of by name (remembered). */
    var sortByDate by mutableStateOf(repo.sortByDate)
        private set

    fun changeSortByDate(on: Boolean) { sortByDate = on; repo.sortByDate = on }

    /** Map/terrain data along the active track (fuel, surface, obstacles, elevation); null while it is analysed. */
    var trackData by mutableStateOf<TrackData?>(null)
        internal set

    val activeEntry: GpxRepository.Entry? by derivedStateOf {
        entries.firstOrNull { e -> e.gpx.tracks.indices.any { e.trackKey(it) == activeKey } }
    }
    val activeIndex: Int? by derivedStateOf {
        activeEntry?.let { e -> e.gpx.tracks.indices.first { e.trackKey(it) == activeKey } }
    }
    val activeTrack: Track? by derivedStateOf { activeIndex?.let { activeEntry?.gpx?.tracks?.get(it) } }

    /** At the end of a stage: key and track of the next one in the same file (ACT days, TET sections). */
    val nextStage: Pair<String, Track>? by derivedStateOf {
        val e = activeEntry ?: return@derivedStateOf null
        val i = activeIndex ?: return@derivedStateOf null
        val n = if (activeReversed) i - 1 else i + 1
        e.gpx.tracks.getOrNull(n)?.let { e.trackKey(n) to it }
    }

    /** File and track of [key]; null if it is no longer in the list. */
    fun find(key: String): Pair<GpxRepository.Entry, Track>? = entries.firstNotNullOfOrNull { e ->
        e.gpx.tracks.indices.firstOrNull { e.trackKey(it) == key }?.let { e to e.gpx.tracks[it] }
    }

    /** Re-read the GPX files from disk. */
    suspend fun reload() = reading.withLock { // one after the other: the last one has the newest list
        do {
            val before = deletions
            val known = entries
            // Saving a waypoint reads all files again: the followed track must not count as a new one then
            val read = withContext(Dispatchers.IO) { repo.loadAll().map { e -> known.firstOrNull { it.file == e.file }?.let { e.copy(gpx = e.gpx.keeping(it.gpx)) } ?: e } }
            // A file deleted meanwhile may still be in what was read
            if (before == deletions) entries = read
        } while (before != deletions)
    }

    private val reading = Mutex()
    /** Files or parts of files deleted so far ([reload] compares). */
    private var deletions = 0

    /** After files were changed or removed outside the list (sync folder): also visibility, colors and the followed track. */
    suspend fun reloadAll() {
        reload()
        hidden = repo.hiddenKeys()
        colors = repo.chosenColors()
        activeKey = repo.activeKey
    }

    /** The followed track was ridden to its end: the stage after it, still offered for a while. */
    var stageAfter by mutableStateOf<StageAfter?>(null)
        internal set

    /** The followed track is done ([NavState.finished]): stop following, offer the next stage. */
    fun finish() {
        val next = nextStage?.let { (key, track) -> StageAfter(key, track.name, activeReversed) }
        follow(null)
        stageAfter = next
    }

    /** Where along the track its following goes on, after a way back to it; for the navigation engine ([TrackSync]). */
    var resumeAtM: Double? = null
        internal set

    /** Follow a track (null = stop following). */
    fun follow(key: String?, reversed: Boolean = false) {
        stageAfter = null
        resumeAtM = null
        activeKey = key; repo.activeKey = key
        activeReversed = reversed; repo.activeReversed = reversed
    }

    fun setVisible(keys: List<String>, visible: Boolean) {
        hidden = if (visible) hidden - keys.toSet() else hidden + keys
        repo.setHidden(hidden)
    }

    /** Gives one track its own color; 0 = automatic again. */
    fun setColor(key: String, color: Int) {
        colors = if (color == 0) colors - key else colors + (key to color)
        repo.setChosenColors(colors)
    }

    /** Shows or hides one POI of a file ([w]), or all of them (null). */
    fun setPoiVisible(entry: GpxRepository.Entry, w: Waypoint?, visible: Boolean) {
        hidden = if (w == null) PoiVisibility.setAll(hidden, entry.poiKey, visible)
            else PoiVisibility.set(hidden, entry.poiKey, entry.gpx.waypoints, w, visible)
        repo.setHidden(hidden)
    }

    /** [w] was deleted: a new POI at the same place must not start hidden. */
    fun forgetPoi(fileName: String, w: Waypoint) {
        val e = entries.firstOrNull { it.file.name == fileName } ?: return
        val key = PoiVisibility.key(e.poiKey, w)
        if (key in hidden && e.gpx.waypoints.none { PoiVisibility.key(e.poiKey, it) == key }) { hidden = hidden - key; repo.setHidden(hidden) }
    }

    fun delete(entry: GpxRepository.Entry) {
        repo.delete(entry)
        deletions++
        entries = entries - entry
        hidden = repo.hiddenKeys()
        colors = repo.chosenColors()
        activeKey = repo.activeKey
    }

    /** Deletes only the tracks or only the POIs of [entry]; the file's other half stays in the list. */
    fun delete(entry: GpxRepository.Entry, part: GpxPart) {
        val left = repo.delete(entry, part)
        deletions++
        entries = entries.mapNotNull { if (it == entry) left else it }
        hidden = repo.hiddenKeys()
        colors = repo.chosenColors()
        activeKey = repo.activeKey
    }

    /** Key of the track with this ride-log fingerprint, if it is in the list. */
    suspend fun keyOf(fingerprint: String): String? = withContext(Dispatchers.Default) {
        entries.firstNotNullOfOrNull { e ->
            e.gpx.tracks.indices.firstOrNull { RideLogFormat.fingerprint(e.gpx.tracks[it]) == fingerprint }?.let(e::trackKey)
        }
    }

    /** Adds a GPX file from Northstar's own storage to the list. */
    suspend fun add(file: java.io.File) {
        withContext(Dispatchers.IO) { repo.importFile(file) }
        reload()
    }

    /** Imports a GPX/ZIP file; returns the new entries. */
    suspend fun import(uri: Uri): Result<List<GpxRepository.Entry>> =
        withContext(Dispatchers.IO) { runCatching { repo.import(uri) } }.onSuccess {
            // Re-read from disk: the activity may have been recreated while the file picker was open,
            // and an initial load still running must not hide the new file
            reload()
        }
}

/**
 * Import with feedback: on success the map shows the new tracks, otherwise a message says why not.
 * [onShow] moves the map to their area.
 */
@Composable
internal fun rememberGpxImport(tracks: TrackController, onShow: (BoundingBox) -> Unit): (Uri) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return { uri ->
        scope.launch {
            tracks.import(uri).onSuccess { list ->
                list.mapNotNull { it.gpx.boundingBox }.reduceOrNull { a, b -> a.union(b) }?.let(onShow)
                Toast.makeText(context, "Imported: ${list.joinToString { it.title }}", Toast.LENGTH_SHORT).show()
            }.onFailure { e ->
                Log.w("Northstar", "GPX import failed: $uri", e)
                Toast.makeText(context, "No valid GPX file: ${e.message?.take(80) ?: e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** Keeps map layers and the navigation engine in line with the tracks, and loads the active track's map data. */
@Composable
internal fun TrackSync(tracks: TrackController, map: NorthstarMap, look: MapLook, settings: Settings, nav: NavState?) {
    LaunchedEffect(Unit) { tracks.reload() }
    // Look of tracks and POIs (Settings › Tracks / POIs)
    LaunchedEffect(settings.trackWidth, settings.trackColor, settings.trackOpacity, settings.poiColor, settings.poiSize) {
        map.tracks.setStyle(settings.trackWidth, settings.trackColor.takeIf { it != 0 }, settings.trackOpacity, settings.poiColor, settings.poiSize)
    }

    val entries = tracks.entries
    val hidden = tracks.hidden
    val activeKey = tracks.activeKey
    val activeReversed = tracks.activeReversed
    val activeTrack = tracks.activeTrack

    // Map layers: visible tracks with stable colors, active track, visible POIs
    // While a route leads to a track's start, that track is not active yet but already shows its riding direction; the same
    // for a track left for a fuel station, which stays on the map even if it is hidden otherwise
    val colors = tracks.colors
    val left = TrackDetour.state.collectAsState().value?.track
    val approach = (RouteNavigator.active.collectAsState().value?.then ?: left)?.copy(alongM = null)
    LaunchedEffect(entries, hidden, colors, activeKey, activeReversed, approach) {
        val items = entries.flatMap { e ->
            e.gpx.tracks.mapIndexedNotNull { ti, t ->
                val key = e.trackKey(ti)
                if (key in hidden && key != activeKey && key != left?.key) null else TracksLayer.Item(
                    key, t, TracksLayer.autoColor(t, e.colorSlot, ti), ownColor = colors[key],
                    reversed = approach?.key == key && approach.reversed, ends = key != RouteNavigator.KEY,
                )
            }
        }
        // POIs (waypoints) have their own switches, independent of the file's tracks
        val waypoints = entries.flatMap { e -> e.gpx.waypoints.filter { PoiVisibility.isShown(hidden, e.poiKey, it) } }
        map.tracks.setTracks(items, activeKey, activeReversed, waypoints)
    }
    // Navigation engine (runs in the service): set the followed track in the background
    val waypointsOfFile = tracks.activeEntry?.gpx?.waypoints.orEmpty()
    LaunchedEffect(activeTrack, activeReversed, waypointsOfFile) {
        withContext(Dispatchers.Default) { Navigation.setTrack(activeTrack, activeReversed, waypointsOfFile, tracks.resumeAtM) }
    }
    // Map/terrain data along the active track: fuel stations, surface, obstacles, elevation.
    // Once per track – it doesn't depend on the direction, so "Reverse" keeps it.
    LaunchedEffect(activeTrack) {
        if (tracks.trackData?.track !== activeTrack) tracks.trackData = null
        val t = activeTrack ?: return@LaunchedEffect
        if (tracks.trackData != null) return@LaunchedEffect
        val data = withContext(Dispatchers.IO) {
            TrackDataLoader.load(t, map.dataStore, look.dem, ensureActive = { ensureActive() })
        }
        withContext(Dispatchers.Default) { Navigation.setTrackData(t, data.fuel, data.surface, data.elevation) }
        tracks.trackData = data
    }
    LaunchedEffect(tracks.trackData) {
        map.tracks.setObstacles(tracks.trackData?.surface?.obstacles?.onTrack?.map { it.item }.orEmpty())
    }
    SurfaceSync(tracks, map, settings)
    TrackFinishSync(tracks, nav)
    // Progress along the track and the off-track line
    LaunchedEffect(nav?.match, activeKey) {
        val match = nav?.match
        map.tracks.setProgress(match?.alongM)
        val fix = nav?.fix
        if (match != null && match.offTrack && fix != null) map.tracks.setOffTrackLine(fix.lat, fix.lon, match.nearestLat, match.nearestLon)
        else map.tracks.clearOffTrackLine()
    }
}
