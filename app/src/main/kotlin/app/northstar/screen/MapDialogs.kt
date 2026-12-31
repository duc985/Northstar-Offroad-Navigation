package app.northstar.screen

import app.northstar.core.nav.Obstacle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.northstar.core.gpx.Waypoint
import app.northstar.core.nav.NavState
import app.northstar.core.search.NamedPlace
import app.northstar.map.NorthstarMap
import app.northstar.routing.RouteNavigator
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.mapsforge.core.model.LatLong

/** Open dialog: info of a POI or track (tap on it) or the point menu (crosshair, remote A, long press). */
@Stable
internal class MapDialogs {
    var waypoint by mutableStateOf<Waypoint?>(null)
    /** A place of the map itself (fuel station, café …). */
    var place by mutableStateOf<NamedPlace?>(null)
    /** Key of the tapped track. */
    var track by mutableStateOf<String?>(null)
    /** A gate, barrier or ford on the followed track. */
    var obstacle by mutableStateOf<Obstacle?>(null)
    /** The ways back to the track left for a fuel station ([WaysBackDialog]). */
    var waysBack by mutableStateOf(false)
    /** "Discard the way back?" ([ForgetWayBackDialog]). */
    var forgetWay by mutableStateOf(false)
    /** The info of the destination: its pin was tapped. */
    var destination by mutableStateOf(false)
    val infoOpen get() = destination || waysBack || forgetWay || waypoint != null || place != null || track != null || obstacle != null
    var location by mutableStateOf<LatLong?>(null)
        private set

    /** Opens the point menu for [ll] with a pin on the map. */
    fun openPoint(map: NorthstarMap, ll: LatLong) { location = ll; map.tracks.setPin(ll) }

    /** Crosshair or remote A: the destination or a POI right under the crosshair opens its info, any other place the point menu. */
    fun openCenter(map: NorthstarMap) {
        val center = map.center
        val own = map.tracks.waypointAt(center, CROSSHAIR_RADIUS)
        val symbol = map.tracks.mapSymbolAt(center, CROSSHAIR_RADIUS)
        val openSymbol = map.tracks.onSymbolTap
        when {
            map.destinationLayer.isAt(center, CROSSHAIR_RADIUS) -> destination = true
            own != null -> waypoint = own
            symbol != null && openSymbol != null -> openSymbol(symbol) { openPoint(map, center) }
            else -> openPoint(map, center)
        }
    }

    fun closePoint(map: NorthstarMap) { location = null; map.tracks.setPin(null) }
}

/** How far (dp) a POI may be from the middle of the crosshair: the symbol still touches it. */
private const val CROSSHAIR_RADIUS = 14f

/** Connects the map's taps to the dialogs and the dock, and shows the open dialog. */
@Composable
internal fun MapDialogsHost(
    dialogs: MapDialogs, map: NorthstarMap, dock: DockState, nav: NavState?, tracks: TrackController, camera: MapCamera,
    onOpenModule: (String) -> Unit, savePoi: (NamedPlace) -> Unit,
    onStart: (key: String) -> Unit, onFollow: (key: String?, reversed: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    DisposableEffect(map) {
        var lookup: Job? = null
        map.destinationLayer.onTap = { dialogs.destination = true }
        map.tracks.onWaypointTap = { dialogs.waypoint = it }
        map.tracks.onObstacleTap = { dialogs.obstacle = it }
        map.tracks.onSymbolTap = { at, pass ->
            lookup?.cancel()
            lookup = scope.launch {
                val place = mapPlace(at, map)
                if (place != null) dialogs.place = place else pass()
            }
        }
        // With the dock behind it: while riding, the followed track is often where the rider taps for the buttons
        map.tracks.onTrackTap = { key -> dialogs.track = key; dock.show() }
        map.tracks.onLongPressAt = { ll -> dialogs.openPoint(map, ll) }
        map.tracks.onMapTap = { dock.show() }
        onDispose { map.destinationLayer.onTap = null; map.tracks.onWaypointTap = null; map.tracks.onObstacleTap = null; map.tracks.onSymbolTap = null; map.tracks.onTrackTap = null; map.tracks.onLongPressAt = null; map.tracks.onMapTap = null }
    }

    if (dialogs.destination) DestinationDialog(nav, map, tracks, onOpenModule, onNavigate = { camera.resumeFollow() }, savePoi) { dialogs.destination = false }
    dialogs.waypoint?.let { w ->
        MapPoiDialog(w, nav, map, onOpenModule, onNavigate = { camera.resumeFollow() }) { dialogs.waypoint = null }
    }
    dialogs.place?.let { p ->
        MapPoiDialog(p.asWaypoint(), nav, map, onOpenModule, onNavigate = { camera.resumeFollow() }, kind = p.kind, onTrack = tracks.activeKey != null && tracks.activeKey != RouteNavigator.KEY, onSave = { savePoi(p) }) { dialogs.place = null }
    }
    dialogs.obstacle?.let { o ->
        ObstacleDialog(o, nav, tracks, onTrackInfo = { dialogs.obstacle = null; dialogs.track = tracks.activeKey }) { dialogs.obstacle = null }
    }
    dialogs.track?.let { key ->
        MapTrackDialog(key, tracks, map, camera, onStart, onFollow) { dialogs.track = null }
    }
    if (dialogs.waysBack) WaysBackDialog(tracks, onForget = { dialogs.waysBack = false; dialogs.forgetWay = true }) { dialogs.waysBack = false }
    if (dialogs.forgetWay) ForgetWayBackDialog(tracks) { dialogs.forgetWay = false }
    dialogs.location?.let { ll ->
        MapPointDialog(ll, nav, tracks, onOpenModule, onNavigate = { camera.resumeFollow() }, savePoi = savePoi) {
            dialogs.closePoint(map)
        }
    }
}
