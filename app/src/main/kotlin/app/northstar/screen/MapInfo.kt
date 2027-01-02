package app.northstar.screen

import app.northstar.ui.NorthstarColors
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.util.Log
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.Waypoint
import app.northstar.core.nav.NavState
import app.northstar.core.search.NamedPlace
import app.northstar.core.search.SearchCategory
import app.northstar.data.TrackDataLoader
import app.northstar.gpx.shareTrack
import app.northstar.map.NorthstarMap
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator
import app.northstar.search.Destination
import app.northstar.search.SpotReader
import app.northstar.ui.PoiFacts
import app.northstar.ui.PoiInfoDialog
import app.northstar.ui.TrackInfoDialog
import app.northstar.ui.TrackSummary
import app.northstar.ui.coords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.mapsforge.core.model.LatLong

// Info about a track or POI: loaded the same way for the GPX page (ⓘ) and for a tap on the map, which opens the
// dialogs below with the buttons to ride there.

/** Figures of [t], the followed track in its riding direction. That one is analysed already; others are read from the map now (cancelled with the popup). */
internal suspend fun trackSummary(t: Track, tracks: TrackController, map: NorthstarMap): TrackSummary {
    val reversed = tracks.activeReversed && t === tracks.activeTrack
    return tracks.trackData?.takeIf { it.track === t }?.let { summarize(it, reversed) }
        ?: withContext(Dispatchers.IO) { summarize(TrackDataLoader.load(t, map.dataStore, map.dem) { ensureActive() }, reversed) }
}

/** Address of [w] from the installed maps and its distance from the rider. */
internal suspend fun poiFacts(w: Waypoint, nav: NavState?, map: NorthstarMap) = PoiFacts(
    withContext(Dispatchers.IO) { SpotReader(map.dataStore).read(w.lat, w.lon) { ensureActive() } },
    distanceTo(w, nav),
)

/** What the map's symbol at [at] stands for, from the installed maps; null if they don't say. */
internal suspend fun mapPlace(at: LatLong, map: NorthstarMap): NamedPlace? = withContext(Dispatchers.IO) {
    try { SpotReader(map.dataStore).placeAt(at.latitude, at.longitude) }
    catch (e: Exception) { Log.w("MapInfo", "symbol not found in the map", e); null }
}

internal fun NamedPlace.asWaypoint() = Waypoint(lat, lon, name, kind.replaceFirstChar { it.uppercase() }.takeIf { !name.contains(kind, ignoreCase = true) })

private fun distanceTo(w: Waypoint, nav: NavState?): Double? = nav?.fix?.let { distanceMeters(GeoPoint(it.lat, it.lon), GeoPoint(w.lat, w.lon)) }

/** A track tapped on the map: its info with "Start" ([onStart]: the start dialog) – or, while it is followed, reverse and stop. */
@Composable
internal fun MapTrackDialog(
    key: String, tracks: TrackController, map: NorthstarMap, camera: MapCamera, onStart: (key: String) -> Unit,
    onFollow: (key: String?, reversed: Boolean) -> Unit, onDismiss: () -> Unit,
) {
    val (entry, track) = tracks.find(key) ?: run { LaunchedEffect(key) { onDismiss() }; return }
    val quiet = MaterialTheme.colorScheme.surfaceContainerHighest
    val context = LocalContext.current
    var stopping by remember(key) { mutableStateOf(false) }
    var reversing by remember(key) { mutableStateOf(false) }
    TrackInfoDialog(
        track, { trackSummary(it, tracks, map) }, tracks.colors[key] ?: 0, { tracks.setColor(key, it) },
        onShow = { onDismiss(); camera.showArea(track.boundingBox) }, onShare = { shareTrack(context, entry.file) }, title = entry.title, showOnMap = !stopping,
        buttons = {
            // Next to "Reverse", easily hit with gloves: stopping asks once. "Stop now" is not where
            // "Stop following" was: a bouncing double tap keeps following
            if (stopping) {
                PanelButton("Stop now", NorthstarColors.Danger, NorthstarColors.Night, Modifier.weight(1f)) { onDismiss(); onFollow(null, false) }
                PanelButton("Keep following", quiet, Color.White, Modifier.weight(1f)) { stopping = false }
            } else if (key == tracks.activeKey) {
                PanelButton("Reverse", quiet, Color.White, Modifier.weight(1f)) { reversing = true }
                PanelButton("Stop following", quiet, Color.White, Modifier.weight(1f)) { stopping = true }
            } else {
                PanelButton("Start", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Modifier.weight(1f)) { onDismiss(); onStart(key) }
            }
        },
        onDismiss = onDismiss,
    )
    if (reversing) ReverseDialog(tracks, { k, r -> onDismiss(); onFollow(k, r) }) { reversing = false }
}

/** A POI tapped on the map: its info with "Navigate here", the same as in the point menu ([MapPointDialog]); [onSave]: not an own POI yet. */
@Composable
internal fun MapPoiDialog(
    w: Waypoint, nav: NavState?, map: NorthstarMap, onOpenModule: (String) -> Unit, onNavigate: () -> Unit,
    /** A place of the map: what it is ("fuel", "cafe"). */ kind: String = "POI", /** A track is followed: a fuel station is a detour from it. */ onTrack: Boolean = false,
    onSave: (() -> Unit)? = null, onDismiss: () -> Unit,
) {
    PoiInfoDialog(
        w, { poiFacts(it, nav, map) },
        buttons = {
            onSave?.let { save -> PanelButton("Save as POI", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White) { save(); onDismiss() } }
            ToolHint(if (onTrack && kind == SearchCategory.FUEL.kind) "Navigate here – then “Back to track” leads you back" else "Navigate here")
            ProfileButton(kind = kind)
            val target = NamedPlace(w.name?.replace('_', ' ') ?: coords(w.lat, w.lon), kind, w.lat, w.lon)
            CloseWhenNavigating(RouteGoal(target), onDismiss)
            RouterButtons(RouteGoal(target), distanceTo(w, nav), onOpenModule = { onDismiss(); onOpenModule(it) }) { p ->
                Destination.set(target)
                RouteNavigator.start(p, target)
                onNavigate(); onDismiss()
            }
        },
        onDismiss = onDismiss,
    )
}
