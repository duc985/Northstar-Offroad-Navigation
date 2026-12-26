package app.northstar.ui

import app.northstar.core.units
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import app.northstar.core.nav.NavState
import app.northstar.core.nav.ObstacleKind
import app.northstar.map.TracksLayer
import app.northstar.screen.TrackAhead

/**
 * Navigation data for the active track: remaining distance (by surface) and offset, arrival, next waypoint, next fuel
 * station, next obstacle and remaining climb; when off track a red warning with an arrow to the track.
 * [screenUpDeg] is read in the draw phase only, so the arrow follows the map rotation without
 * recomposing the screen every frame.
 */
@Composable
internal fun NavPanel(
    nav: NavState, screenUpDeg: () -> Float, modifier: Modifier = Modifier, minWidth: Dp = 0.dp,
    /** Off track: a tap on the red warning routes back to the track (riding aid); null = not offered. */
    onBackToTrack: (() -> Unit)? = null,
    /** Unpaved and paved still to come, arrival (not off the track: there the way back counts), as far as chosen in [lines]. */
    ahead: TrackAhead? = null, lines: AheadLines = AheadLines(bar = true, surface = true, arrival = true),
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
            Text("to track", color = fg, fontSize = 14.sp)
            if (onBackToTrack != null) Text("Back to track ›", color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
        } else {
            Text(units.longDistance(match.remainingM), color = fg, fontSize = 34.sp, style = MapNumber)
            Text(
                if (match.distanceToTrackM >= 20) "left · ${distance(match.distanceToTrackM)} off" else "left",
                color = muted, fontSize = 14.sp,
            )
            ahead?.let { SurfaceLeft(it, lines) }
        }
        nav.nextObstacle?.let { o ->
            val (label, color) = when (o.item.kind) {
                ObstacleKind.GATE -> o.item.label to NorthstarColors.Warn
                ObstacleKind.BARRIER -> o.item.label to NorthstarColors.Danger
                ObstacleKind.FORD -> "Ford" to Color(0xFF7FB8FF)
            }
            Row(Modifier.padding(top = 2.dp)) {
                Text("$label · ", color = if (off) fg else color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(distance(o.distanceM), color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        nav.nextWaypoint?.let { w ->
            PairRow(TracksLayer.cleanName(w.waypoint.name).ifEmpty { "Waypoint" }, units.longDistance(w.distanceM), fg)
        }
        nav.nextFuel?.let { f ->
            val detour = if (f.offsetM >= 100) " (+${units.longDistance(f.offsetM)})" else ""
            PairRow("⛽ ${f.item.name ?: "Fuel"}", "${units.longDistance(f.distanceM)}$detour", fg)
        }
        nav.climb?.takeIf { it.upM >= 10 || it.downM >= 10 }?.let { c ->
            PairRow("↑ ${units.heightText(c.upM)}", "↓ ${units.heightText(c.downM)}", fg, bold = false)
        }
    }
}

/** [first] and [second] on one line, or below each other where that is too narrow: only a long [first] (a name) is ever cut, never the distance. */
@Composable
private fun PairRow(first: String, second: String, color: Color, bold: Boolean = true) {
    FlowRow(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
        Text(first, color = color, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(second, color = color, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = if (bold) FontWeight.Bold else null, maxLines = 1)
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
