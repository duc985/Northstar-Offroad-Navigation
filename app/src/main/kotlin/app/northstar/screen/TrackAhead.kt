package app.northstar.screen

import app.northstar.core.nav.timeLeftText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.northstar.core.nav.NavState
import app.northstar.core.nav.SurfaceProgress
import app.northstar.core.nav.SurfaceSplit
import app.northstar.core.units
import app.northstar.location.RidePace
import app.northstar.settings.Settings
import app.northstar.ui.AheadLines
import app.northstar.ui.ArrivalRow
import app.northstar.ui.FitText
import app.northstar.ui.MapNumber
import app.northstar.ui.NorthstarColors
import app.northstar.ui.TripActions
import app.northstar.ui.TripKeys
import app.northstar.ui.UnpavedLeft
import app.northstar.ui.WayBar
import app.northstar.ui.mapCard
import androidx.compose.ui.graphics.Color

/**
 * What is still to come on the followed track, by surface, and when its end is reached. [progress] = null: the map knows
 * nothing about the surface (or is still being read), then only the arrival is there.
 */
internal class TrackAhead(val progress: SurfaceProgress?, val alongM: Double, val reversed: Boolean, val left: SurfaceSplit, val seconds: Double, /** The share of the way that is ridden, 0..1. */ val done: Float = 0f) {
    /** Time of day at the end of the track, if the rider goes on now without breaks. */
    val arrival: String get() = "≈ " + units.clock(System.currentTimeMillis() + (seconds * 1000).toLong())
    /** The same as riding time still to come: "≈ 2 h 05". */
    val timeLeft: String get() = "≈ " + timeLeftText(seconds)

    /** "2 h 05", beside the arrival, which says that it is an estimate. */
    val timeText: String get() = timeLeftText(seconds)

    /** What the rider chose to see ([Settings.timeLeft]). */
    fun end(asTimeLeft: Boolean): String = if (asTimeLeft) timeLeft else arrival
}

/** Null while no track is followed. [progress] belongs to the track of [nav]. */
internal fun trackAhead(nav: NavState?, progress: SurfaceProgress?): TrackAhead? {
    val match = nav?.match ?: return null
    val known = progress?.takeIf { it.known }
    val left = known?.left(match.alongM, nav.reversed) ?: SurfaceSplit(0.0, 0.0, match.remainingM)
    val total = match.doneM + match.remainingM
    return TrackAhead(known, match.alongM, nav.reversed, left, RidePace.secondsFor(left), if (total > 0) (match.doneM / total).toFloat().coerceIn(0f, 1f) else 0f)
}

internal fun trackAhead(nav: NavState?, tracks: TrackController): TrackAhead? =
    if (tracks.activeKey == null) null else trackAhead(nav, tracks.trackData?.takeIf { it.track === tracks.activeTrack }?.surface?.progress)

/** What a tap on the arrival or the time left does. */
internal const val END_LABEL = "Arrival or time left"

/** [low]: no height for the bar (phone in landscape). */
internal fun aheadLines(s: Settings, low: Boolean = false) = AheadLines(s.aheadBar && !low, s.aheadSurface, s.aheadArrival)

/** Dashboard: the trip box on the small map. The tank and the next fuel station are in the panel beside it. */
@Composable
internal fun TrackAheadCard(ahead: TrackAhead, lines: AheadLines, actions: TripActions, modifier: Modifier) {
    Column(modifier.mapCard().padding(horizontal = 10.dp, vertical = 8.dp)) {
        ArrivalRow(ahead.arrival.takeIf { lines.arrival }, ahead.left.totalM, large = 22.sp, small = 17.sp)
        if (lines.arrival) Text(ahead.timeText, color = NorthstarColors.Muted, fontSize = 15.sp, maxLines = 1)
        if (lines.bar) WayBar(ahead)
        if (lines.surface) UnpavedLeft(ahead)
        TripKeys(actions, Modifier.padding(top = 8.dp))
    }
}

/** The same as a tile of the dashboard in portrait: what doesn't fit its height is left out, the buttons never. */
@Composable
internal fun TripTile(ahead: TrackAhead, actions: TripActions, modifier: Modifier) = BoxWithConstraints(modifier) {
    val width = maxWidth
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            FitText(ahead.arrival, Color.White, MapNumber.copy(fontSize = 22.sp), width * 0.42f)
            FitText(ahead.timeText + " · " + units.longDistance(ahead.left.totalM), NorthstarColors.Muted, MapNumber.copy(fontSize = 15.sp), width * 0.52f)
        }
        // Whatever height is left between the figures and the buttons
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val free = maxHeight
            val surface = free >= 24.dp + 19.dp * LocalDensity.current.fontScale
            if (free >= 16.dp) Column {
                WayBar(ahead, Modifier.height(minOf(free, 24.dp)))
                if (surface) UnpavedLeft(ahead)
            }
        }
        TripKeys(actions)
    }
}
