package app.northstar.ui

import app.northstar.screen.END_LABEL
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
    SurfaceGroup.PAVED -> Color(0xFF8FB0BC)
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
internal class SurfaceRow(val label: String, val value: String, val color: Color, val swatch: Color? = null, val large: Boolean = false)

private val SWATCH = 9.dp
private val SWATCH_GAP = 5.dp
private val LABEL_GAP = 6.dp

/**
 * The largest font factor (1 … 0.5) that [fits]. Tried in steps, not calculated: Android enlarges small text more than
 * large text, so a font at 80 % is wider than 80 %.
 */
internal fun shrinkToFit(fits: (Float) -> Boolean): Float = (100 downTo 50 step 4).firstOrNull { fits(it / 100f) }?.let { it / 100f } ?: 0.5f

/** Lines that belong together: too wide for the card (large system font), all of them get smaller alike – never cut. */
@Composable
internal fun SurfaceRows(rows: List<SurfaceRow>) {
    val measurer = rememberTextMeasurer()
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        fun label(k: Float) = base.copy(fontSize = 12.sp * k)
        fun value(row: SurfaceRow, k: Float) = base.copy(fontSize = (if (row.large) 18.sp else 16.sp) * k, fontWeight = FontWeight.Bold)
        fun width(text: String, style: TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width + 1
        val room = constraints.maxWidth
        val k = remember(rows.map { it.label + it.value }, room, density, base) {
            shrinkToFit { k ->
                rows.all { r ->
                    val fixed = with(density) { LABEL_GAP.toPx() + if (r.swatch != null) (SWATCH + SWATCH_GAP).toPx() else 0f }
                    fixed + width(r.label, label(k)) + width(r.value, value(r, k)) <= room
                }
            }
        }
        Column {
            for (r in rows) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (r.swatch != null) Box(Modifier.padding(end = SWATCH_GAP).size(SWATCH).background(r.swatch, RoundedCornerShape(2.dp)))
                Text(r.label, color = if (r.color == Color.White) NorthstarColors.Muted else r.color, style = label(k), maxLines = 1, softWrap = false, modifier = Modifier.weight(1f).padding(end = LABEL_GAP))
                Text(r.value, color = r.color, style = value(r, k), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Which lines the cards on the map show (Settings › Tracks). */
internal class AheadLines(val bar: Boolean, val surface: Boolean, val arrival: Boolean, /** The time left instead of the arrival. */ val timeLeft: Boolean = false, val low: Boolean = false)

/**
 * Bar, unpaved and paved still to come, and the arrival at the end of the track (or the time left), as far as chosen in
 * [lines]. [onTime]: a tap on the arrival changes between the two, it gets a field of its own then, large enough for gloves.
 */
@Composable
internal fun SurfaceLeft(ahead: TrackAhead, lines: AheadLines, onTime: (() -> Unit)? = null) {
    val left = ahead.left
    val end = SurfaceRow(if (lines.timeLeft) "time left" else "arrival", ahead.end(lines.timeLeft), Color.White)
    val rows = buildList {
        if (lines.surface && ahead.progress != null) {
            add(SurfaceRow("unpaved", units.longDistance(left.unpavedM), SurfaceGroup.UNPAVED.color, SurfaceGroup.UNPAVED.color, large = true))
            add(SurfaceRow("paved", units.longDistance(left.pavedM), Color.White, SurfaceGroup.PAVED.color))
            // The map says nothing about a good part of it: without this line the figures wouldn't add up
            if (left.muchUnknown) add(SurfaceRow("unknown", units.longDistance(left.unknownM), Color.White, SurfaceGroup.UNKNOWN.color))
        }
        if (lines.arrival && onTime == null) add(end)
    }
    ahead.progress?.let { p -> if (lines.bar) SurfaceBar(p, ahead.alongM, ahead.reversed, Modifier.padding(vertical = 3.dp)) }
    SurfaceRows(rows)
    if (lines.arrival && onTime != null) Box(
        Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = if (lines.low) 40.dp else 48.dp).clip(RoundedCornerShape(10.dp)).background(NorthstarColors.Inset)
            .clickable(role = Role.Button, onClickLabel = END_LABEL, onClick = onTime).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { SurfaceRows(listOf(end)) }
}

/** The same for the dashboard in portrait, in little height: distance and arrival, the bar, then every surface still to come. */
@Composable
internal fun SurfaceLeft(ahead: TrackAhead, timeLeft: Boolean) {
    val left = ahead.left
    val end = ahead.end(timeLeft)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val total = units.longDistance(left.totalM)
        val large = LocalTextStyle.current.copy(fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        val small = LocalTextStyle.current.copy(fontSize = 14.sp)
        val measurer = rememberTextMeasurer()
        fun width(text: String, style: TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        // Long figures ("≈ 10:25 PM", large system font): first the word goes, then both get smaller – never cut
        val room = constraints.maxWidth - with(LocalDensity.current) { 10.dp.roundToPx() }
        val figures = width(total, large) + width(end, large)
        val fitted = remember(total, end, room, large, LocalDensity.current) {
            fun sized(k: Float) = large.copy(fontSize = large.fontSize * k)
            sized(shrinkToFit { k -> width(total, sized(k)) + width(end, sized(k)) <= room })
        }
        Row {
            Text(total, color = Color.White, style = fitted, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
            if (figures + width(" left", small) <= room) Text(" left", color = NorthstarColors.Muted, style = small, maxLines = 1, modifier = Modifier.alignByBaseline())
            Spacer(Modifier.weight(1f))
            Text(end, color = Color.White, style = fitted, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
        }
    }
    val p = ahead.progress ?: return
    SurfaceBar(p, ahead.alongM, ahead.reversed, Modifier.padding(vertical = 2.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        SurfacePart("unpaved", left.unpavedM, SurfaceGroup.UNPAVED)
        SurfacePart("paved", left.pavedM, SurfaceGroup.PAVED)
        if (left.muchUnknown) SurfacePart("unknown", left.unknownM, SurfaceGroup.UNKNOWN)
    }
}

@Composable
private fun SurfacePart(label: String, meters: Double, group: SurfaceGroup) = Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 4.dp).size(8.dp).background(group.color, RoundedCornerShape(2.dp)))
        Text(label, color = NorthstarColors.Muted, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
    }
    Text(
        units.longDistance(meters), color = if (group == SurfaceGroup.UNPAVED) group.color else Color.White,
        fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
    )
}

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
