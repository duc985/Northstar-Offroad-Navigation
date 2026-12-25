package app.northstar.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.northstar.core.gpx.Waypoint
import app.northstar.core.nav.NavState
import app.northstar.core.search.NamedPlace
import app.northstar.map.NorthstarMap
import org.mapsforge.core.model.LatLong

/** Open dialog: info of a POI or track (tap on it) or the point menu (crosshair, remote A, long press). */
@Stable
internal class MapDialogs {
    var waypoint by mutableStateOf<Waypoint?>(null)
    /** Key of the tapped track. */
    var track by mutableStateOf<String?>(null)
    val infoOpen get() = waypoint != null || track != null
    var location by mutableStateOf<LatLong?>(null)
        private set

    /** Opens the point menu for [ll] with a pin on the map. */
    fun openPoint(map: NorthstarMap, ll: LatLong) { location = ll; map.tracks.setPin(ll) }

    /** Crosshair or remote A: a POI right under the crosshair opens its info, any other place the point menu. */
    fun openCenter(map: NorthstarMap) {
        val poi = map.tracks.waypointAt(map.center, CROSSHAIR_RADIUS)
        if (poi != null) waypoint = poi else openPoint(map, map.center)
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
    DisposableEffect(map) {
        map.tracks.onWaypointTap = { dialogs.waypoint = it }
        // While riding, the followed track runs through the middle of the map: a tap there still shows the dock
        map.tracks.onTrackTap = { key -> (key != tracks.activeKey || !camera.follow).also { if (it) dialogs.track = key } }
        map.tracks.onLongPressAt = { ll -> dialogs.openPoint(map, ll) }
        map.tracks.onMapTap = { dock.show() }
        onDispose { map.tracks.onWaypointTap = null; map.tracks.onTrackTap = null; map.tracks.onLongPressAt = null; map.tracks.onMapTap = null }
    }

    dialogs.waypoint?.let { w ->
        MapPoiDialog(w, nav, map, onOpenModule, onNavigate = { camera.resumeFollow() }) { dialogs.waypoint = null }
    }
    dialogs.track?.let { key ->
        MapTrackDialog(key, tracks, map, onStart, onFollow) { dialogs.track = null }
    }
    dialogs.location?.let { ll ->
        MapPointDialog(ll, nav, tracks, onOpenModule, onNavigate = { camera.resumeFollow() }, savePoi = savePoi) {
            dialogs.closePoint(map)
        }
    }
}
