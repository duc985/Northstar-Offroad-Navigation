package app.northstar.ui

import app.northstar.screen.LocalRemoteFrame
import androidx.compose.ui.focus.focusRequester
import app.northstar.core.nav.isStation
import app.northstar.core.gpx.Waypoint
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.layout.Layout
import app.northstar.core.units
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NearestFuel
import app.northstar.core.nav.ObstacleKind
import app.northstar.map.TracksLayer
import app.northstar.screen.TrackAhead

/**
 * The trip box of the followed track or route: arrival, time and way still to go, the tank, the unpaved part, next obstacle,
 * waypoint and fuel station, "save this place" and "End"; when off track a red warning with an arrow to the track.
 * [screenUpDeg] is read in the draw phase only, so the arrow follows the map rotation without
 * recomposing the screen every frame.
 */
@Composable
internal fun NavPanel(
    nav: NavState, screenUpDeg: () -> Float, /** "to track" or "to route" (`offTrackLabel`). */ offLabel: String, modifier: Modifier = Modifier, minWidth: Dp = 0.dp,
    /** Off track: a tap on the red warning routes back to the track (riding aid); null = not offered. */
    onBackToTrack: (() -> Unit)? = null,
    /** What is still to come (not off the track: there the way back counts), as far as chosen in [lines]. */
    ahead: TrackAhead? = null, lines: AheadLines = AheadLines(bar = true, surface = true, arrival = true),
    /** The destination of a route. */
    place: String? = null, actions: TripActions? = null,
    /** On the way to a fuel station: opens the ways back to the track left for it. */
    onWaysBack: (() -> Unit)? = null,
    /** Color of the distance to the next fuel (what is left of the range there); null = it has a card of its own below this one. */
    fuelColor: Color? = Color.White,
    /** A tap on the next fuel station opens it (not off the track: there the whole card leads back). */
    onFuel: ((FuelStation) -> Unit)? = null,
    /** A station clearly nearer than the next one on the track: takes its place, only one is shown (off the track it has a card of its own). */
    nearby: NearestFuel? = null,
) {
    val match = nav.match ?: return
    val off = match.offTrack
    Column(
        modifier = modifier
            // Same width as the cards on the left; only the off-track warning may grow for its large arrow + distance
            .then(if (minWidth > 0.dp && !off) Modifier.width(minWidth) else Modifier.widthIn(min = minWidth, max = maxOf(minWidth, 230.dp)))
            .mapCard(if (off) Color(0xF0C62828) else NorthstarColors.MapCard)
            .then(if (off && onBackToTrack != null) Modifier.clickable(onClickLabel = "Back to track", onClick = onBackToTrack) else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.End,
    ) {
        val fg = Color.White
        val muted = if (off) fg else MaterialTheme.colorScheme.onSurfaceVariant
        if (off) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Arrow to the track, relative to the screen orientation (track-up = travel direction)
                DirectionArrow({ (match.bearingToTrackDeg - screenUpDeg()).toFloat() }, fg, Modifier.size(44.dp))
                Text(distance(match.distanceToTrackM), color = fg, fontSize = 34.sp, style = MapNumber)
            }
            Text(offLabel, color = fg, fontSize = 14.sp)
            if (onBackToTrack != null) Text("Back to track ›", color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
        } else {
            ArrivalRow(ahead?.arrival?.takeIf { lines.arrival }, match.remainingM)
            TimeAndTank(ahead?.timeText?.takeIf { lines.arrival })
            if (place != null) Text(place, color = muted, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
            if (match.distanceToTrackM >= 20) Text("${distance(match.distanceToTrackM)} off", color = muted, fontSize = 14.sp)
            ahead?.let { if (lines.bar) WayBar(it); if (lines.surface) UnpavedLeft(it) }
        }
        nav.nextObstacle?.let { o ->
            val (label, color) = when (o.item.kind) {
                ObstacleKind.GATE -> o.item.label to NorthstarColors.Warn
                ObstacleKind.BARRIER -> o.item.label to NorthstarColors.Danger
                ObstacleKind.FORD -> "Ford" to Color(0xFF7FB8FF)
            }
            PairRow(label, distance(o.distanceM), fg, firstColor = if (off) fg else color)
        }
        // A waypoint at the station itself ("… GAS") would only say the same twice
        val atStation = nav.nextWaypoint?.takeIf { w -> nav.nextFuel?.let { w.waypoint.isStation(it.item) } == true }
        nav.nextWaypoint?.takeIf { atStation == null }?.let { w ->
            PairRow(TracksLayer.cleanName(w.waypoint.name).ifEmpty { "Waypoint" }, units.longDistance(w.distanceM), fg)
        }
        if (nearby != null) { if (!off) NearbyStationRow(nearby, screenUpDeg, onFuel?.let { open -> { open(nearby.station) } }) }
        else nav.nextFuel?.takeIf { fuelColor != null }?.let { f -> StationRow(f, if (off) fg else fuelColor ?: fg, onFuel?.takeIf { !off }?.let { open -> { open(f.item) } }) }
        if (onWaysBack != null) WaysBackKey(onWaysBack)
        // Off the track too: that is when a rider gives it up
        if (actions != null) TripKeys(actions, Modifier.padding(top = 4.dp, bottom = 4.dp), pin = Modifier.focusRequester(LocalRemoteFrame.current.pin))
    }
}

/**
 * [first] on the left and [second] on the right of one line, like the rows by surface above. Where that is too narrow [first]
 * (a name) gets up to two lines of its own and [second] the next one: the distance is never cut, a name hardly ever.
 */
@Composable
private fun PairRow(first: String, second: String, color: Color, firstColor: Color = color) {
    Layout(
        {
            Text(first, color = firstColor, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = if (firstColor != color) FontWeight.Bold else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Wider than the whole card (detour with a large system font): smaller, never cut
            BasicText(
                second, style = LocalTextStyle.current.merge(TextStyle(color = color, lineHeight = 18.sp, fontWeight = FontWeight.Bold)),
                maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 15.sp, stepSize = 0.5.sp),
            )
        },
        Modifier.fillMaxWidth().padding(top = 4.dp),
    ) { (name, value), size ->
        val gap = 8.dp.roundToPx()
        val loose = size.copy(minWidth = 0, minHeight = 0)
        val v = value.measure(loose)
        val oneLine = name.maxIntrinsicWidth(size.maxHeight) + gap + v.width <= size.maxWidth
        val n = name.measure(if (oneLine) loose.copy(maxWidth = size.maxWidth - gap - v.width) else loose)
        val h = if (oneLine) maxOf(n.height, v.height) else n.height + v.height
        layout(size.maxWidth, h) {
            n.place(0, if (oneLine) (h - n.height) / 2 else 0)
            v.place(size.maxWidth - v.width, h - v.height)
        }
    }
}

/** Arrow pointing up at 0°, rotated clockwise by [degrees] (read in the draw phase). */
@Composable
internal fun DirectionArrow(degrees: () -> Float, color: Color, modifier: Modifier) {
    Canvas(modifier.graphicsLayer { rotationZ = degrees() }) {
        val w = size.width; val h = size.height
        // Classic arrow (head + shaft) – unambiguous at a glance in any rotation
        val path = Path().apply {
            moveTo(w * 0.5f, 0f)
            lineTo(w * 0.95f, h * 0.48f)
            lineTo(w * 0.64f, h * 0.48f)
            lineTo(w * 0.64f, h)
            lineTo(w * 0.36f, h)
            lineTo(w * 0.36f, h * 0.48f)
            lineTo(w * 0.05f, h * 0.48f)
            close()
        }
        drawPath(path, color)
    }
}

fun distance(m: Double): String = units.shortDistance(m)
