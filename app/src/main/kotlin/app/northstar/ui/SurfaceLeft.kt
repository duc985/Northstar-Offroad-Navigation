package app.northstar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private val SurfaceGroup.color get() = when (this) {
    SurfaceGroup.UNPAVED -> NorthstarColors.Warn
    SurfaceGroup.PAVED -> NorthstarColors.Muted
    SurfaceGroup.UNKNOWN -> Color(0xFF5B6B73)
}
private const val CELLS = 60
private const val RIDDEN_ALPHA = 0.3f

/** The whole track in travel direction, pale where it is ridden, a white mark at the rider. */
@Composable
private fun SurfaceBar(progress: SurfaceProgress, alongM: Double, reversed: Boolean, modifier: Modifier = Modifier) {
    val stretches = remember(progress, reversed) { progress.stretches(CELLS, reversed) }
    val total = progress.total.totalM
    val here = if (total > 0) (progress.done(alongM, reversed).totalM / total).toFloat() else 0f
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val top = 3.dp.toPx(); val h = size.height - 2 * top; val x = here * size.width
        for (s in stretches) {
            val from = (s.from * size.width).toFloat(); val to = (s.to * size.width).toFloat()
            if (from < x) drawRect(s.group.color.copy(alpha = RIDDEN_ALPHA), Offset(from, top), Size(minOf(to, x) - from, h))
            if (to > x) maxOf(from, x).let { drawRect(s.group.color, Offset(it, top), Size(to - it, h)) }
        }
        val w = 4.dp.toPx(); val rim = 1.5.dp.toPx(); val left = (x - w / 2).coerceIn(0f, size.width - w)
        drawRect(NorthstarColors.Night, Offset(left - rim, 0f), Size(w + 2 * rim, size.height))
        drawRoundRect(Color.White, Offset(left, 0f), Size(w, size.height), CornerRadius(w / 2))
    }
}

/** One line of the cards on the map: what on the left (with its color in the bar), the figure on the right. */
@Composable
internal fun SurfaceRow(label: String, value: String, color: Color, swatch: Color? = null, large: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (swatch != null) Box(Modifier.padding(end = 5.dp).size(9.dp).background(swatch, RoundedCornerShape(2.dp)))
        Text(label, color = if (color == Color.White) NorthstarColors.Muted else color, fontSize = 12.sp, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f).padding(end = 6.dp))
        Text(value, color = color, fontSize = if (large) 18.sp else 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

/** Which lines the cards on the map show (Settings › Tracks). */
internal class AheadLines(val bar: Boolean, val surface: Boolean, val arrival: Boolean)

/** Bar, unpaved and paved still to come, and the arrival at the end of the track, as far as chosen in [lines]. */
@Composable
internal fun SurfaceLeft(ahead: TrackAhead, lines: AheadLines) {
    val left = ahead.left
    ahead.progress?.let { p ->
        if (lines.bar) SurfaceBar(p, ahead.alongM, ahead.reversed, Modifier.padding(vertical = 3.dp))
        if (!lines.surface) return@let
        SurfaceRow("unpaved", units.longDistance(left.unpavedM), SurfaceGroup.UNPAVED.color, SurfaceGroup.UNPAVED.color, large = true)
        SurfaceRow("paved", units.longDistance(left.pavedM), Color.White, SurfaceGroup.PAVED.color)
        // The map says nothing about a good part of it: without this line the figures wouldn't add up
        if (left.muchUnknown) SurfaceRow("unknown", units.longDistance(left.unknownM), Color.White, SurfaceGroup.UNKNOWN.color)
    }
    if (lines.arrival) SurfaceRow("arrival", ahead.arrival, Color.White)
}

/** Track info of the followed track: ridden and left by surface, arrival. Nothing for other tracks. */
@Composable
internal fun ProgressTile(track: Track, progress: SurfaceProgress?) {
    val nav by LocationHub.state.collectAsState()
    if (Navigation.followed.first !== track) return
    val ahead = trackAhead(nav, progress) ?: return
    val done = ahead.progress?.done(ahead.alongM, ahead.reversed)
    Tile(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        FigureLabel(NorthstarIcons.Route, "Progress")
        if (ahead.progress != null && done != null) {
            SurfaceBar(ahead.progress, ahead.alongM, ahead.reversed, Modifier.padding(top = 8.dp, bottom = 4.dp))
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
