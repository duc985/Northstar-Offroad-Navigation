package app.northstar.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.nav.NavState
import app.northstar.core.nav.TrackMatch
import app.northstar.core.nav.TrackMatcher
import app.northstar.core.search.NamedPlace
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator
import app.northstar.search.Destination
import app.northstar.ui.coords
import app.northstar.ui.distance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mapsforge.core.model.LatLong

// The point menu: once the map is moved away from the position (by hand or the remote's joystick) a crosshair marks
// the middle; a tap on it (remote: A) opens a menu for that point – navigate there or save it as a POI. A long press
// on the map opens the same menu.

/** Crosshair in the middle of the moved map; the whole circle is the touch target (gloves). */
@Composable
internal fun MapCrosshair(modifier: Modifier, onTap: () -> Unit) {
    Box(
        modifier.size(72.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Menu for this point", onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(56.dp)) {
            val c = center
            val r = size.minDimension / 2
            // Dark outline under a white cross: visible on light and dark map themes
            for ((color, width) in listOf(Color(0xCC000000) to 7.dp.toPx(), Color.White to 3.dp.toPx())) {
                drawCircle(color, radius = r * 0.42f, center = c, style = Stroke(width))
                drawLine(color, Offset(c.x - r, c.y), Offset(c.x - r * 0.42f, c.y), width)
                drawLine(color, Offset(c.x + r * 0.42f, c.y), Offset(c.x + r, c.y), width)
                drawLine(color, Offset(c.x, c.y - r), Offset(c.x, c.y - r * 0.42f), width)
                drawLine(color, Offset(c.x, c.y + r * 0.42f), Offset(c.x, c.y + r), width)
            }
            drawCircle(Color(0xFFE53935), radius = 3.dp.toPx(), center = c)
        }
    }
}

/**
 * Menu for a map point: distance (straight and along the followed track), name, "Navigate here" (profile, offline /
 * online – the same as for a search result: the point becomes the destination) and "Save as POI" (into "My POIs").
 */
@Composable
internal fun MapPointDialog(
    ll: LatLong, nav: NavState?, tracks: TrackController, onOpenModule: (String) -> Unit,
    onNavigate: () -> Unit, savePoi: (NamedPlace) -> Unit, onDismiss: () -> Unit,
) {
    val fix = nav?.fix
    val straight = fix?.let { distanceMeters(GeoPoint(it.lat, it.lon), GeoPoint(ll.latitude, ll.longitude)) }
    // Distance along the active track: from the current position (which moves on, or comes only later) to the point
    // projected onto the track.
    // Projecting onto a long track takes a moment – in the background, the dialog fills in
    val curAlong = nav?.match?.alongM
    val activeTrack = tracks.activeTrack
    val reversed = tracks.activeReversed
    val projection by produceState<TrackMatch?>(null, ll, activeTrack) {
        value = null
        val t = activeTrack ?: return@produceState
        value = withContext(Dispatchers.Default) { TrackMatcher(t).update(ll.latitude, ll.longitude, null, null) }
    }
    val point = projection
    val off = point?.distanceToTrackM
    val along = if (point == null || curAlong == null) null else if (reversed) curAlong - point.alongM else point.alongM - curAlong
    var name by remember(ll) { mutableStateOf(poiName()) }
    val place = { NamedPlace(name.trim().ifEmpty { poiName() }, MAP_POINT, ll.latitude, ll.longitude) }

    ToolDialog("This point", onDismiss) {
        val facts = listOfNotNull(
            straight?.let { "${distance(it)} away (straight line)" },
            along?.takeIf { (off ?: 0.0) < 500 }?.let { if (it >= 0) "${distance(it)} ahead on the track" else "${distance(-it)} behind on the track" },
            off?.takeIf { it >= 20 }?.let { "${distance(it)} from the track" },
            coords(ll.latitude, ll.longitude),
        )
        ToolHint(facts.joinToString(" · "))
        OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().typedByTouch())
        PanelButton("Save as POI", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White) {
            savePoi(place().copy(kind = poiStamp())); onDismiss()
        }
        ToolHint("Navigate here")
        ProfileButton()
        CloseWhenNavigating(RouteGoal(place()), onDismiss)
        RouterButtons(RouteGoal(place()), straight, onOpenModule = { onDismiss(); onOpenModule(it) }) { p ->
            val target = place()
            Destination.set(target)
            RouteNavigator.start(p, target)
            onNavigate(); onDismiss()
        }
    }
}

/** Kind of a destination that is just a point on the map. */
internal const val MAP_POINT = "Map point"
