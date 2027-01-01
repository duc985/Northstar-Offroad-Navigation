package app.northstar.screen

import app.northstar.core.units
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.northstar.core.daylight
import app.northstar.core.nav.FuelAhead
import app.northstar.core.nav.FuelCheck
import app.northstar.core.nav.FuelLevel
import app.northstar.core.nav.NavState
import app.northstar.core.nav.TrackJoin
import app.northstar.core.search.NamedPlace
import app.northstar.core.search.distanceLabel
import app.northstar.fuel.FuelTrip
import app.northstar.location.LocationHub
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator
import app.northstar.settings.Settings
import app.northstar.ui.distance
import java.util.Locale

// Riding aids on the map (Settings › Functions): "Back to track" on the existing off-track warning, the next-fuel
// warning and the daylight text of the status line.

/**
 * The red off-track warning (NavPanel on the map, guidance box on the dashboard) routes back when tapped – for a
 * followed track, not a route (that one is recalculated by itself). Null = not offered.
 */
internal fun backToTrackAction(tracks: TrackController, settings: Settings, open: () -> Unit): (() -> Unit)? =
    open.takeIf { settings.offTrackWarning && tracks.activeKey != null && tracks.activeKey != RouteNavigator.KEY }

/** Under the distance of the red warning: what the arrow leads to. The own route is followed like a track, but it is none for the rider. */
internal fun offTrackLabel(activeKey: String?): String = if (activeKey == RouteNavigator.KEY) "to route" else "to track"

/** "Back to track": route (offline or online – the rider picks) to the track's nearest point, then follow it again. */
@Composable
internal fun BackToTrackDialog(tracks: TrackController, onOpenModule: (String) -> Unit, onDismiss: () -> Unit) {
    val nav by LocationHub.state.collectAsState()
    val fix = currentFix(nav)
    val key = tracks.activeKey
    val track = tracks.activeTrack
    val join = if (track != null && fix != null) TrackJoin.nearest(track, fix.lat, fix.lon) else null
    if (key == null || track == null || key == RouteNavigator.KEY) { LaunchedEffect(Unit) { onDismiss() }; return }
    val busy by RouteNavigator.busy.collectAsState()
    val name = track.name.ifBlank { tracks.activeEntry?.title ?: "track" }
    ToolDialog("Back to track", onDismiss) {
        ToolHint(join?.let { "Nearest point of “$name”: ${distanceLabel(it.distanceM)} away" } ?: "No GPS right now – routing needs a position.")
        if (join != null) {
            val goal = RouteGoal(NamedPlace(name, "Back to track", join.lat, join.lon), RouteNavigator.TrackRef(key, tracks.activeReversed, join.alongM))
            CloseWhenNavigating(goal, onDismiss)
            // Stays open until the route is there: closed at once, nothing would tell whether the tap did anything
            busy?.let { RoutingNow(it); return@ToolDialog }
            ProfileButton()
            ToolHint("Navigate there, then follow the track again")
            RouterButtons(goal, join.distanceM, onOpenModule = { onDismiss(); onOpenModule(it) }) { p ->
                RouteNavigator.start(p, goal.destination, goal.then)
                if (RouteNavigator.busy.value == null) onDismiss()
            }
        }
    }
}

/** Next fuel on the followed track against the range (dashboard row and map warning); null = nothing to say. */
internal fun fuelAhead(nav: NavState?, tracks: TrackController, rangeKm: Double): FuelAhead? {
    val match = nav?.match ?: return null
    if (tracks.activeKey == null) return null
    val station = nav.nextFuel?.let { (it.distanceM + it.offsetM) / 1000 }
    // From the same fix as the station: the track's data can be there before the first fix that knows its stations
    return FuelCheck.check(rangeKm, station, match.remainingM / 1000, nav.fuelKnown)
}

/** [fuelAhead] for the whole screen, its level without flicker (core `FuelCheck.steady`). */
@Composable
internal fun rememberFuelAhead(nav: NavState?, tracks: TrackController): FuelAhead? {
    val trip by FuelTrip.state.collectAsState()
    val before = remember(tracks.activeKey) { arrayOfNulls<FuelLevel>(1) } // no state: read for the next fix only
    return fuelAhead(nav, tracks, trip.gauge.rangeKm)?.let { FuelCheck.steady(it, before[0]) }.also { before[0] = it?.level }
}

/** Status line: "☀ 16:31 · 1 h 12" (sunset, daylight left) or "☾ ↑ 08:42" (next sunrise) – calculated offline. */
internal fun daylightText(lat: Double, lon: Double, nowMs: Long): Pair<String, Boolean>? {
    val d = daylight(lat, lon, nowMs)
    val left = d.leftMs; val set = d.sunsetMs; val rise = d.nextSunriseMs
    return when {
        left != null && set != null -> {
            val h = left / 3_600_000; val m = (left / 60_000) % 60
            "☀ ${units.clock(set)} · " + (if (h > 0) String.format(Locale.US, "%d h %02d", h, m) else "$m min") to (left < 3_600_000)
        }
        rise != null -> "☾ ↑ ${units.clock(rise)}" to false
        d.dark -> "☾ polar night" to false
        else -> null
    }
}
