package app.northstar.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Waypoint
import app.northstar.core.nav.NavState
import app.northstar.core.search.NamedPlace
import app.northstar.map.NorthstarMap
import app.northstar.ui.WaypointDialog
import app.northstar.ui.distance
import org.mapsforge.core.model.LatLong

/** Open dialog: waypoint details (tap on a waypoint) or the point menu (crosshair, remote A, long press). */
@Stable
internal class MapDialogs {
    var waypoint by mutableStateOf<Waypoint?>(null)
    var location by mutableStateOf<LatLong?>(null)
        private set

    /** Opens the point menu for [ll] with a pin on the map. */
    fun openPoint(map: NorthstarMap, ll: LatLong) { location = ll; map.tracks.setPin(ll) }

    fun closePoint(map: NorthstarMap) { location = null; map.tracks.setPin(null) }
}

/** Connects the map's taps to the dialogs and the dock, and shows the open dialog. */
@Composable
internal fun MapDialogsHost(
    dialogs: MapDialogs, map: NorthstarMap, dock: DockState, nav: NavState?, tracks: TrackController, camera: MapCamera,
    onOpenModule: (String) -> Unit, savePoi: (NamedPlace) -> Unit,
) {
    DisposableEffect(map) {
        map.tracks.onWaypointTap = { dialogs.waypoint = it }
        map.tracks.onLongPressAt = { ll -> dialogs.openPoint(map, ll) }
        map.tracks.onMapTap = { dock.show() }
        onDispose { map.tracks.onWaypointTap = null; map.tracks.onLongPressAt = null; map.tracks.onMapTap = null }
    }

    dialogs.waypoint?.let { w ->
        val fix = nav?.fix
        val text = fix?.let { "${distance(distanceMeters(GeoPoint(it.lat, it.lon), GeoPoint(w.lat, w.lon)))} away (straight line)" }
        WaypointDialog(w, text) { dialogs.waypoint = null }
    }
    dialogs.location?.let { ll ->
        MapPointDialog(ll, nav, tracks, onOpenModule, onNavigate = { camera.resumeFollow() }, savePoi = savePoi) {
            dialogs.closePoint(map)
        }
    }
}
