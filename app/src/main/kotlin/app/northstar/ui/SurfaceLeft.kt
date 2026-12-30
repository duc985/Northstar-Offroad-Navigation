package app.northstar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import app.northstar.map.PositionLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.northstar.core.gpx.Track
import app.northstar.core.nav.SurfaceGroup
import app.northstar.core.nav.SurfaceProgress
import app.northstar.core.nav.SurfaceSplit
import app.northstar.core.units
import app.northstar.location.LocationHub
import app.northstar.location.Navigation
import app.northstar.screen.TrackAhead
import app.northstar.screen.trackAhead
import kotlin.math.roundToInt

// The followed track by surface: what is behind the rider and what is still to come. On the map (NavPanel), on the
// dashboard (screen/TrackAhead.kt) and in the track info.

internal object SurfaceColors {
    val UNPAVED = NorthstarColors.Warn
    val PAVED = Color(0xFF8FB0BC)
    val UNKNOWN = Color(0xFF5B6B73)
}
private val SurfaceGroup.color get() = when (this) {
    SurfaceGroup.UNPAVED -> SurfaceColors.UNPAVED
    SurfaceGroup.PAVED -> SurfaceColors.PAVED
    SurfaceGroup.UNKNOWN -> SurfaceColors.UNKNOWN
}
private const val CELLS = 60
private const val RIDDEN_ALPHA = 0.3f

/**
 * The whole track in travel direction, pale where it is ridden, the rider's arrow of the map on it. Without a [TrackAhead.progress]
 * (the map knows nothing about the surface) in one color.
 */
@Composable
internal fun WayBar(ahead: TrackAhead, modifier: Modifier = Modifier) {
    val progress = ahead.progress
    val stretches = remember(progress, ahead.reversed) { progress?.stretches(CELLS, ahead.reversed) }
    val here = ahead.done
    Canvas(modifier.fillMaxWidth().height(24.dp)) {
        val h = 9.dp.toPx(); val top = (size.height - h) / 2; val x = here * size.width
        fun part(from: Float, to: Float, color: Color) {
            if (from < x) drawRect(color.copy(alpha = RIDDEN_ALPHA), Offset(from, top), Size(minOf(to, x) - from, h))
            if (to > x) maxOf(from, x).let { drawRect(color, Offset(it, top), Size(to - it, h)) }
        }
        if (stretches == null) part(0f, size.width, SurfaceColors.PAVED)
        else for (s in stretches) part((s.from * size.width).toFloat(), (s.to * size.width).toFloat(), s.group.color)
        val a = size.height * 0.5f; val cx = x.coerceIn(a, size.width - a); val cy = size.height / 2
        val arrow = Path().apply { moveTo(cx + a, cy); lineTo(cx - a * 0.85f, cy - a * 0.75f); lineTo(cx - a * 0.45f, cy); lineTo(cx - a * 0.85f, cy + a * 0.75f); close() }
        drawPath(arrow, Color.White, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
        drawPath(arrow, Color(PositionLayer.ARROW))
    }
}

/**
 * The largest font factor (1 … 0.5) that [fits]. Tried in steps, not calculated: Android enlarges small text more than
 * large text, so a font at 80 % is wider than 80 %.
 */
internal fun shrinkToFit(fits: (Float) -> Boolean): Float = (100 downTo 50 step 4).firstOrNull { fits(it / 100f) }?.let { it / 100f } ?: 0.5f

/** Which lines the cards on the map show (Settings › Tracks). */
internal class AheadLines(val bar: Boolean, val surface: Boolean, val arrival: Boolean)

/** Track info of the followed track: ridden and left by surface, arrival. Nothing for other tracks. */
@Composable
internal fun ProgressTile(track: Track, progress: SurfaceProgress?) {
    val nav by LocationHub.state.collectAsState()
    val (followed, reversed) = Navigation.followed
    if (followed !== track) return
    val ahead = trackAhead(nav?.on(track, reversed), progress) ?: return
    val done = ahead.progress?.done(ahead.alongM, ahead.reversed)
    Tile(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        FigureLabel(NorthstarIcons.Route, "Progress")
        if (ahead.progress != null && done != null) {
            WayBar(ahead, Modifier.padding(top = 8.dp, bottom = 4.dp))
            ProgressRow("", "ridden", "left", null, Color.White)
            val rows: List<Pair<SurfaceGroup, (SurfaceSplit) -> Double>> = listOf(
                SurfaceGroup.UNPAVED to { it.unpavedM }, SurfaceGroup.PAVED to { it.pavedM }, SurfaceGroup.UNKNOWN to { it.unknownM },
            )
            for ((group, meters) in rows) {
                if (group == SurfaceGroup.UNKNOWN && meters(ahead.progress.total) < UNKNOWN_FROM_M) continue
                ProgressRow(
                    group.name.lowercase(), units.longDistance(meters(done)), units.longDistance(meters(ahead.left)), group.color,
                    if (group == SurfaceGroup.UNPAVED) group.color else Color.White,
                )
            }
            FigureNote("unpaved = gravel, unpaved and trail together")
        }
        val minutes = (ahead.seconds / 60).roundToInt()
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Arrival, without breaks", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("${ahead.arrival} · ${minutes / 60}:${"%02d".format(java.util.Locale.US, minutes % 60)} h", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

/** Below this, "unknown" is only the noise of matching the track to the map. */
private const val UNKNOWN_FROM_M = 100.0

@Composable
private fun ProgressRow(label: String, ridden: String, left: String, swatch: Color?, color: Color) {
    val head = swatch == null
    val style = if (head) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium
    val ink = if (head) MaterialTheme.colorScheme.onSurfaceVariant else color
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (swatch != null) Box(Modifier.padding(end = 8.dp).size(10.dp).background(swatch, RoundedCornerShape(2.dp)))
        Text(label, style = style, color = ink, modifier = Modifier.weight(1f))
        Text(ridden, style = style, color = if (head) ink else Color.White, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(0.8f))
        Text(left, style = style, color = ink, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(0.8f))
    }
}
