package app.northstar.screen

import app.northstar.core.nav.timeLeftText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import app.northstar.ui.SurfaceLeft
import app.northstar.ui.SurfaceRow
import app.northstar.ui.SurfaceRows
import app.northstar.ui.mapCard
import androidx.compose.ui.graphics.Color

/**
 * What is still to come on the followed track, by surface, and when its end is reached. [progress] = null: the map knows
 * nothing about the surface (or is still being read), then only the arrival is there.
 */
internal class TrackAhead(val progress: SurfaceProgress?, val alongM: Double, val reversed: Boolean, val left: SurfaceSplit, val seconds: Double) {
    /** Time of day at the end of the track, if the rider goes on now without breaks. */
    val arrival: String get() = "≈ " + units.clock(System.currentTimeMillis() + (seconds * 1000).toLong())
    /** The same as riding time still to come: "≈ 2 h 05". */
    val timeLeft: String get() = "≈ " + timeLeftText(seconds)

    /** What the rider chose to see ([Settings.timeLeft]). */
    fun end(asTimeLeft: Boolean): String = if (asTimeLeft) timeLeft else arrival
}

/** Null while no track is followed. [progress] belongs to the track of [nav]. */
internal fun trackAhead(nav: NavState?, progress: SurfaceProgress?): TrackAhead? {
    val match = nav?.match ?: return null
    val known = progress?.takeIf { it.known }
    val left = known?.left(match.alongM, nav.reversed) ?: SurfaceSplit(0.0, 0.0, match.remainingM)
    return TrackAhead(known, match.alongM, nav.reversed, left, RidePace.secondsFor(left))
}

internal fun trackAhead(nav: NavState?, tracks: TrackController): TrackAhead? =
    if (tracks.activeKey == null) null else trackAhead(nav, tracks.trackData?.takeIf { it.track === tracks.activeTrack }?.surface?.progress)

/** What a tap on the arrival or the time left does. */
internal const val END_LABEL = "Arrival or time left"

/** [low]: no height for the bar (phone in landscape). */
internal fun aheadLines(s: Settings, low: Boolean = false) = AheadLines(s.aheadBar && !low, s.aheadSurface, s.aheadArrival, s.timeLeft, low)

/** Dashboard: what is left of the track, on the map ("Fuel on track" and the arrival are also in the fuel panel). */
@Composable
internal fun TrackAheadCard(ahead: TrackAhead, lines: AheadLines, modifier: Modifier, onTime: () -> Unit) {
    // The remote has the row "Track end" for it
    Column(modifier.mapCard().then(if (lines.arrival) Modifier.notFramed().clickable(onClickLabel = END_LABEL, onClick = onTime) else Modifier).padding(horizontal = 10.dp, vertical = 8.dp)) {
        SurfaceRows(listOf(SurfaceRow("left", units.longDistance(ahead.left.totalM), Color.White)))
        SurfaceLeft(ahead, lines)
    }
}
