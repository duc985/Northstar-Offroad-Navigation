package app.northstar.ui

import app.northstar.core.units
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.RideTime
import app.northstar.core.nav.SurfaceClass
import java.util.Locale
import kotlin.math.roundToInt

/** What the map and terrain data say about a track (tiles in the ⓘ popup on the GPX page). */
class TrackSummary(
    /** Shares (0–1) of the known surface, paved → trail; null without a map. */
    val surface: List<Pair<SurfaceClass, Double>>?,
    val upM: Double?,
    val downM: Double?,
    val maxM: Double?,
    /** Elevation along the track in travel direction, a few dozen values for the small chart. */
    val profile: List<Double>?,
    val fuelCount: Int,
    /** Rough riding time in hours (road/off-road averages, [RideTime]). */
    val rideHours: Double,
    /** Elevations from terrain data, not from the GPX: the climb is an estimate. */
    val climbEstimated: Boolean = false,
)


// ---------------------------------------------------------------- figures of the followed track

/** Surface, climb, fuel and riding time of a track as tiles (what the map knows; the ⓘ of a track on the tracks page). */
@Composable
internal fun FigureTiles(summary: TrackSummary?, progress: TrackProgress?) {
    if (summary == null) {
        Hint("Analysing the track …")
        return
    }
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        summary.surface?.takeIf { it.isNotEmpty() }?.let { parts -> add { m -> SurfaceTile(parts, m) } }
        if (summary.upM != null) add { m -> ClimbTile(summary, m) }
        add { m -> FuelTile(summary.fuelCount, progress, m) }
        add { m -> RideTimeTile(summary.rideHours, m) }
    }
    TileGrid(tiles) { t, m -> t(m.heightIn(min = 104.dp)) }
}

@Composable
private fun FigureLabel(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun FigureValue(value: String, unit: String) {
    // One text on one line: as two texts in a row, a narrow tile put the unit on a line of its own. Too wide for
    // the tile, the figure gets smaller (Compose's auto-size is not used: the tile rows are sized by intrinsics,
    // which it does not report right).
    val unitStyle = MaterialTheme.typography.bodyMedium.toSpanStyle().copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    var size by remember(value, unit) { mutableStateOf(24.sp) }
    Text(
        buildAnnotatedString { append(value); withStyle(unitStyle) { append(" $unit") } },
        style = MapNumber, fontSize = size, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp),
        onTextLayout = { if (it.hasVisualOverflow && size.value > 16f) size = (size.value - 2f).sp },
    )
}

@Composable
private fun FigureNote(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
    )
}

internal fun surfaceColor(c: SurfaceClass) = when (c) {
    SurfaceClass.PAVED -> NorthstarColors.Paved
    SurfaceClass.GRAVEL -> NorthstarColors.Gravel
    SurfaceClass.UNPAVED -> NorthstarColors.Unpaved
    SurfaceClass.TRAIL -> NorthstarColors.Trail
    SurfaceClass.UNKNOWN -> Color.Gray
}

@Composable
private fun SurfaceTile(parts: List<Pair<SurfaceClass, Double>>, modifier: Modifier) {
    Tile(modifier) {
        FigureLabel(NorthstarIcons.Layers, "Surface")
        Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(10.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((c, share) in parts) Box(Modifier.weight(share.toFloat().coerceAtLeast(0.01f)).height(10.dp).background(surfaceColor(c)))
        }
        // Legend: the largest shares (the bar shows all)
        Column(Modifier.padding(top = 8.dp)) {
            for ((c, share) in parts.sortedByDescending { it.second }.take(3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(surfaceColor(c), RoundedCornerShape(2.dp)))
                    Text(
                        "${c.name.lowercase()} ${(share * 100).roundToInt()} %", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ClimbTile(s: TrackSummary, modifier: Modifier) {
    Tile(modifier) {
        FigureLabel(NorthstarIcons.Terrain, "Climb")
        FigureValue((if (s.climbEstimated) "↑ ≈" else "↑ ") + units.height(s.upM!!), units.heightUnit)
        s.profile?.takeIf { it.size >= 3 }?.let { Sparkline(it) }
        // Non-breaking spaces: a narrow tile wraps between the figures, not between a figure and its unit
        FigureNote(listOfNotNull(s.downM?.let { "↓\u00A0${units.height(it)}\u00A0${units.heightUnit}" }, s.maxM?.let { "top\u00A0${units.height(it)}\u00A0${units.heightUnit}" }, "from terrain data".takeIf { s.climbEstimated }).joinToString(" · "))
    }
}

@Composable
private fun Sparkline(values: List<Double>) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(24.dp).padding(top = 6.dp)) {
        val min = values.min(); val span = (values.max() - min).coerceAtLeast(50.0)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = (size.height - (v - min) / span * size.height).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun FuelTile(count: Int, progress: TrackProgress?, modifier: Modifier) {
    Tile(modifier) {
        val next = progress?.nextFuelM
        FigureLabel(NorthstarIcons.Fuel, if (next != null) "Next fuel" else "Fuel")
        if (next != null) {
            FigureValue(units.longDistanceNumber(next), units.distanceUnit)
            FigureNote(progress.nextFuelName ?: plural(count, "station") + " near the track")
        } else {
            FigureValue("$count", if (count == 1) "station" else "stations")
            FigureNote(if (count == 0) "None within ${units.distance(5000.0, 0)} of the track" else "within ${units.distance(5000.0, 0)} of the track")
        }
    }
}

@Composable
private fun RideTimeTile(hours: Double, modifier: Modifier) {
    Tile(modifier) {
        FigureLabel(NorthstarIcons.Clock, "Riding time")
        val minutes = (hours * 60).roundToInt()
        FigureValue("≈ ${minutes / 60}:${"%02d".format(Locale.US, minutes % 60)}", "h")
        FigureNote("${units.speed(RideTime.ROAD_KMH / 3.6)} ${units.speedUnit} road · ${units.speed(RideTime.OFFROAD_KMH / 3.6)} ${units.speedUnit} off-road, no breaks")
    }
}
