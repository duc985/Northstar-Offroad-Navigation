package app.northstar.screen

import app.northstar.core.units
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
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
import app.northstar.routing.RouteNavigator
import app.northstar.settings.Settings
import app.northstar.ui.distance
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Riding aids on the map (Settings › Functions): "Back to track" on the existing off-track warning, the next-fuel
// warning and the daylight text of the status line.

/**
 * The red off-track warning (NavPanel on the map, guidance box on the dashboard) routes back when tapped – for a
 * followed track, not a route (that one is recalculated by itself). Null = not offered.
 */
internal fun backToTrackAction(tracks: TrackController, settings: Settings, open: () -> Unit): (() -> Unit)? =
    open.takeIf { settings.offTrackWarning && tracks.activeKey != null && tracks.activeKey != RouteNavigator.KEY }

/** "Back to track": route (offline or online – the rider picks) to the track's nearest point, then follow it again. */
@Composable
internal fun BackToTrackDialog(tracks: TrackController, onOpenModule: (String) -> Unit, onDismiss: () -> Unit) {
    val nav by LocationHub.state.collectAsState()
    val fix = nav?.fix
    val key = tracks.activeKey
    val track = tracks.activeTrack
    val join = if (track != null && fix != null) TrackJoin.nearest(track, fix.lat, fix.lon) else null
    if (key == null || track == null || key == RouteNavigator.KEY) { LaunchedEffect(Unit) { onDismiss() }; return }
    val name = track.name.ifBlank { tracks.activeEntry?.title ?: "track" }
    ToolDialog("Back to track", onDismiss) {
        ToolHint(join?.let { "Nearest point of “$name”: ${distanceLabel(it.distanceM)} away" } ?: "No GPS position yet – routing needs one.")
        if (join != null) {
            ProfileButton()
            ToolHint("Navigate there, then follow the track again")
            RouterButtons(onOpenModule = { onDismiss(); onOpenModule(it) }) { p ->
                RouteNavigator.start(p, NamedPlace(name, "Back to track", join.lat, join.lon), RouteNavigator.TrackRef(key, tracks.activeReversed))
                onDismiss()
            }
        }
    }
}

/** Next fuel on the followed track against the range (dashboard row and map warning); null = nothing to say. */
internal fun fuelAhead(nav: NavState?, tracks: TrackController, rangeKm: Double): FuelAhead? {
    val match = nav?.match ?: return null
    if (tracks.activeKey == null) return null
    val station = nav.nextFuel?.let { (it.distanceM + it.offsetM) / 1000 }
    val known = tracks.trackData?.track === tracks.activeTrack && tracks.trackData != null
    return FuelCheck.check(rangeKm, station, match.remainingM / 1000, known)
}

/** The range doesn't reach the next fuel on the track (or the track's end when none is ahead). ✕ hides it until it changes. */
@Composable
internal fun FuelWarningBanner(nav: NavState?, tracks: TrackController, settings: Settings) {
    val trip by FuelTrip.state.collectAsState()
    val f = if (settings.fuelWarning) fuelAhead(nav, tracks, trip.gauge.rangeKm) else null
    val short = f?.level == FuelLevel.SHORT
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(short, f?.stationKm == null) { hidden = false }
    if (!short || hidden) return
    val range = "range ${units.fromKm(trip.gauge.rangeKm).toInt()} ${units.distanceUnit}"
    val text = f!!.stationKm?.let { "Next fuel ${units.fromKm(it).toInt()} ${units.distanceUnit} · $range" } ?: "No fuel on track · $range"
    Banner(text, "OK", color = Color(0xF0E65100), onClose = null) { hidden = true }
}

/** Status line: "☀ 16:31 · 1 h 12" (sunset, daylight left) or "☾ ↑ 08:42" (next sunrise) – calculated offline. */
internal fun daylightText(lat: Double, lon: Double, nowMs: Long): Pair<String, Boolean>? {
    val d = daylight(lat, lon, nowMs)
    val left = d.leftMs; val set = d.sunsetMs; val rise = d.nextSunriseMs
    return when {
        left != null && set != null -> {
            val h = left / 3_600_000; val m = (left / 60_000) % 60
            "☀ ${CLOCK.format(Instant.ofEpochMilli(set))} · " + (if (h > 0) String.format(Locale.US, "%d h %02d", h, m) else "$m min") to (left < 3_600_000)
        }
        rise != null -> "☾ ↑ ${CLOCK.format(Instant.ofEpochMilli(rise))}" to false
        d.dark -> "☾ polar night" to false
        else -> null
    }
}

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
