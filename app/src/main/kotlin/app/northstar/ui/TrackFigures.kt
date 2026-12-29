package app.northstar.ui

import app.northstar.core.units
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.northstar.core.nav.RideTime
import app.northstar.core.nav.SurfaceClass
import app.northstar.core.nav.SurfaceProgress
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
    /** Ridden and left by surface, for the followed track ([ProgressTile]). */
    val progress: SurfaceProgress? = null,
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
                    Box(Modifier.size(8.dp).surfaceSwatch(c))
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
private fun FuelTile(count: Int, progress: TrackProgress?, modifier: Modifier) {
    Tile(modifier) {
        val next = progress?.nextFuelM
        FigureLabel(NorthstarIcons.Fuel, if (next != null) "Fuel on track" else "Fuel")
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
