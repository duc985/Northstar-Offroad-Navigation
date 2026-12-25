package app.northstar.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import app.northstar.core.gpx.Track
import app.northstar.core.nav.SurfaceRun
import app.northstar.data.SurfaceStore
import app.northstar.data.TrackDataLoader
import app.northstar.map.NorthstarMap
import app.northstar.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * "Track by surface": the surface of all tracks on the map, one after the other in the background, those nearest to the
 * middle of the map first. What the maps say about a track is kept ([SurfaceStore]), so it takes time only once.
 */
@Composable
internal fun SurfaceSync(tracks: TrackController, map: NorthstarMap, settings: Settings) {
    val context = LocalContext.current
    val store = remember(map) { SurfaceStore(File(context.cacheDir, "surface"), map.dataStore.signature) }
    var known by remember(map) { mutableStateOf<Map<Track, List<SurfaceRun>>>(emptyMap()) }
    val entries = tracks.entries
    val hidden = tracks.hidden
    val active = tracks.activeTrack
    val on = settings.colorBySurface

    LaunchedEffect(known, on) { map.tracks.setSurfaces(if (on) known else emptyMap()) }
    LaunchedEffect(map, entries, hidden, active, on) {
        if (!on) return@LaunchedEffect
        val all = entries.flatMapTo(HashSet()) { it.gpx.tracks }
        if (!all.containsAll(known.keys)) known = known.filterKeys { it in all }
        // The followed track is analysed anyway, with fuel and obstacles: the others wait for it
        if (active != null) {
            val data = snapshotFlow { tracks.trackData }.first { it?.track === active }
            data?.surface?.let { known = known + (active to it.runs) }
        }
        val center = map.center
        val open = shownTracks(entries.map { e -> e.gpx.tracks.mapIndexed { i, t -> e.trackKey(i) to t } }.flatten(), hidden)
            .filter { it !== active && it !in known }
            .sortedBy { distanceTo(it, center.latitude, center.longitude) }
        for (t in open) {
            val runs = withContext(Dispatchers.IO) {
                store.load(t) ?: TrackDataLoader.loadSurface(t, map.dataStore) { ensureActive() }?.runs?.also { store.save(t, it) }
            }
            if (runs != null) known = known + (t to runs)
        }
    }
}

internal fun shownTracks(all: List<Pair<String, Track>>, hidden: Set<String>): List<Track> = all.filter { it.first !in hidden }.map { it.second }

/** How far the track's area is from the point, in degrees (0 = inside): only for the order. */
internal fun distanceTo(t: Track, lat: Double, lon: Double): Double {
    val b = t.boundingBox
    return abs(lat - lat.coerceIn(b.minLat, b.maxLat)) + abs(lon - lon.coerceIn(b.minLon, b.maxLon))
}
