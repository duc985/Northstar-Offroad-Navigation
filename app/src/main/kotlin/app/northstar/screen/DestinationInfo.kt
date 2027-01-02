package app.northstar.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.nav.NavState
import app.northstar.core.search.NamedPlace
import app.northstar.map.NorthstarMap
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator
import app.northstar.search.Destination
import app.northstar.ui.PoiInfoDialog

/**
 * The destination's pin was tapped: what is there, and "Stop navigation" on the way to it, else the routers and
 * "Remove destination". Closes by itself when the destination is gone (arrived meanwhile).
 */
@Composable
internal fun DestinationDialog(
    nav: NavState?, map: NorthstarMap, tracks: TrackController, onOpenModule: (String) -> Unit, onNavigate: () -> Unit,
    savePoi: (NamedPlace) -> Unit, onDismiss: () -> Unit,
) {
    val destination by Destination.place.collectAsState()
    val place = destination ?: run { LaunchedEffect(Unit) { onDismiss() }; return }
    val active by RouteNavigator.active.collectAsState()
    val goal = RouteGoal(place)
    val quiet = MaterialTheme.colorScheme.surfaceContainerHighest
    // Saved already, or chosen from the rider's own POIs
    val saved = remember(place, tracks.entries) { tracks.entries.any { e -> e.gpx.waypoints.any { distanceMeters(GeoPoint(it.lat, it.lon), GeoPoint(place.lat, place.lon)) < SAME_PLACE_M } } }
    PoiInfoDialog(
        remember(place) { place.asWaypoint() }, { poiFacts(it, nav, map) },
        buttons = {
            val underWay = active?.goal?.isSame(goal) == true
            // Side by side: on a low screen the address above needs the room
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!saved) PanelButton("Save as POI", quiet, Color.White, Modifier.weight(1f)) { savePoi(if (place.kind == MAP_POINT) place.copy(kind = poiStamp()) else place); onDismiss() }
                if (underWay) PanelButton("Stop navigation", Color(0xFFD50000), Color.White, Modifier.weight(1f)) { RouteNavigator.stop(); onDismiss() }
                else PanelButton("Remove destination", quiet, Color.White, Modifier.weight(1f)) { Destination.set(null); onDismiss() }
            }
            if (!underWay) {
                ToolHint("Navigate here")
                ProfileButton(kind = place.kind)
                CloseWhenNavigating(goal, onDismiss)
                val away = nav?.fix?.let { distanceMeters(GeoPoint(it.lat, it.lon), GeoPoint(place.lat, place.lon)) }
                RouterButtons(goal, away, onOpenModule = { onDismiss(); onOpenModule(it) }) { p ->
                    RouteNavigator.start(p, place)
                    onNavigate(); onDismiss()
                }
            }
        },
        onDismiss = onDismiss,
    )
}

/** Closer than this it is the same place. */
private const val SAME_PLACE_M = 5.0
