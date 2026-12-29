package app.northstar.screen

import app.northstar.core.nav.FuelAhead
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.HomePage
import app.northstar.core.UprightLayout
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NearestFuel
import app.northstar.core.nav.TrackMatch
import app.northstar.core.units
import app.northstar.fuel.FuelTrip
import app.northstar.fuel.TripMeters
import app.northstar.obd.ObdHub
import app.northstar.obd.ObdLink
import app.northstar.settings.Settings
import app.northstar.ui.GearButton
import app.northstar.ui.MapNumber
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SettingsSection
import app.northstar.ui.SurfaceLeft
import app.northstar.ui.depth
import kotlin.math.roundToInt

// The dashboard in portrait: the map on top, a strip with what matters while riding (speed, next curve or the way back to
// the track, engine with its warnings) and below it one of the pages "Home" goes through. Sizes: core UprightLayout.

private val BOX_SHAPE = RoundedCornerShape(12.dp)
private fun Modifier.box() = clip(BOX_SHAPE).background(NorthstarColors.Inset)

/** What the pages show; [match] is null while no track is followed. */
internal class UprightData(
    val nav: NavState?, val gpsOk: Boolean, val tracks: TrackController, val settings: Settings, val nearestFuel: NearestFuel?,
    val screenUpDeg: () -> Float, val onSettings: (SettingsSection?) -> Unit, val onFuel: (FuelStation) -> Unit, val onBackToTrack: (() -> Unit)?,
    /** The next fuel on the track against the range. */
    val fuelAhead: FuelAhead?,
) {
    val match: TrackMatch? = nav?.match?.takeIf { tracks.activeKey != null }
    /** Arrival ↔ time left. */
    fun changeTime() { settings.timeLeft = !settings.timeLeft }
}

/** Strip and page below the map. */
@Composable
internal fun UprightPanels(data: UprightData, page: HomePage, layout: UprightLayout, modifier: Modifier) {
    Column(modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(UprightLayout.GAP.dp)) {
        // Its figures are large already: a larger system font would only push them out
        FontUpTo(if (layout.narrow) 1f else 1.08f) { Strip(data, layout.narrow, Modifier.fillMaxWidth().height(layout.strip.dp)) }
        val m = Modifier.fillMaxWidth().height(layout.page.dp)
        FontUpTo(if (layout.narrow) UprightLayout.MAX_FONT_NARROW else UprightLayout.MAX_FONT_WIDE) {
            when (page) {
                HomePage.RIDE -> RidePage(data, layout.narrow, m)
                HomePage.FUEL -> FuelPage(data, layout.narrow, m)
                HomePage.APPS -> AppsPanels(m, narrow = layout.narrow)
            }
        }
    }
}

/** The system's font size, but not above [max]: these fields have a fixed height. */
@Composable
internal fun FontUpTo(max: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    if (d.fontScale <= max) content() else CompositionLocalProvider(LocalDensity provides Density(d.density, max), content = content)
}

/** Speed with the heading, the next curve (or red: the way back to the track), coolant, battery and the engine light – on every page. */
@Composable
private fun Strip(data: UprightData, narrow: Boolean, modifier: Modifier) {
    val nav = data.nav.takeIf { data.gpsOk }
    Row(
        modifier.panel().padding(horizontal = if (narrow) 8.dp else 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 12.dp),
    ) {
        val speed = nav?.let { "${units.speed(it.speedMps)}" } ?: "–"
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                // On a phone three digits are a bit smaller: the distance to the curve needs its room too
                speed, color = Color.White, fontSize = if (!narrow) 64.sp else if (speed.length > 2) 38.sp else 48.sp,
                lineHeight = if (narrow) 50.sp else 66.sp, style = MapNumber, maxLines = 1, softWrap = false,
            )
            val heading = nav?.let { it.display.headingDeg ?: it.fix.bearingDeg }?.let { "${cardinal(it)} ${it.roundToInt() % 360}°" }
            Text(
                listOfNotNull(units.speedUnit, if (nav?.fix?.simulated == true) "SIM" else null, heading.takeIf { !narrow }).joinToString(" · "),
                color = NorthstarColors.Muted, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false,
            )
        }
        Guidance(
            nav, data.match.takeIf { nav != null }, data.screenUpDeg, Modifier.weight(1f).fillMaxHeight(), data.onBackToTrack,
            figure = if (narrow) 28.sp else 32.sp, narrow = narrow,
        )
        EngineLine(data.settings.coolantWarnC, Modifier, stacked = true)
    }
}

/** Rev scale, tank and range, what is left of the track, the next fuel. */
@Composable
private fun RidePage(data: UprightData, narrow: Boolean, modifier: Modifier) {
    val obd by ObdHub.state.collectAsState()
    Column(modifier.panel().padding(if (narrow) 10.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 8.dp)) {
        RevBar(
            rpm = obd.rpm, maxRpm = data.settings.maxRpm, link = obd.link.takeIf { data.settings.engineData } ?: ObdLink.OFF,
            modifier = Modifier.fillMaxWidth().height(if (narrow) 50.dp else 58.dp).notFramed().clickable(onClickLabel = "OBD2 settings") { data.onSettings(SettingsSection.OBD) },
        )
        if (narrow) {
            Tank(data, narrow = true, Modifier.fillMaxWidth())
            Left(data, Modifier.fillMaxWidth().weight(1f))
        } else Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tank(data, narrow = false, Modifier.weight(1f).fillMaxHeight())
            Left(data, Modifier.weight(1f).fillMaxHeight())
        }
        NextFuel(data, Modifier.fillMaxWidth().height(if (narrow) 46.dp else 52.dp))
    }
}

/** Everything about the tank, the trip meters and "Reset" after a fill-up. */
@Composable
private fun FuelPage(data: UprightData, narrow: Boolean, modifier: Modifier) {
    val trip by FuelTrip.state.collectAsState()
    val trips by TripMeters.state.collectAsState()
    val g = trip.gauge
    val tank = "${units.volume(g.tankL, if (units.gallons) 1 else 0)} · ${units.consumption(g.litersPer100Km)}"
    val ahead = data.fuelAhead
    // [NextFuel] shows the nearest station then
    val onTrackToo = data.nearestFuel != null && data.match != null
    val gear: @Composable () -> Unit = { GearButton("Tank and consumption", Modifier.notFramed()) { data.onSettings(SettingsSection.FUEL) } }
    Column(modifier.panel().padding(if (narrow) 10.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 8.dp)) {
        if (narrow) {
            Tank(data, narrow = true, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TripRow(1, trips.trip1Km, Modifier.weight(1f).fillMaxHeight(), stacked = true)
                TripRow(2, trips.trip2Km, Modifier.weight(1f).fillMaxHeight(), stacked = true)
            }
            NextFuel(data, Modifier.fillMaxWidth().height(46.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Figure("Today", units.distance(trip.todayKm * 1000, 1), Modifier.weight(1f))
                Figure("Since fill-up", units.distance(trip.sinceRefuelKm * 1000, 1), Modifier.weight(1f))
                if (onTrackToo) Figure("Fuel on track", onTrackFigure(data, ahead?.marginKm), Modifier.weight(1f).then(data.nav?.nextFuel?.let { f -> Modifier.clip(BOX_SHAPE).clickable(role = Role.Button) { data.onFuel(f.item) } } ?: Modifier), fuelColor(ahead?.level))
                else Figure("Tank", tank.substringBefore(" ·"), Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FuelReset(Modifier.weight(1f), 48.dp, short = true)
                gear()
            }
        } else {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tank, color = NorthstarColors.Muted, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        gear()
                    }
                    Tank(data, narrow = false, Modifier.fillMaxWidth().weight(1f))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TripRow(1, trips.trip1Km, Modifier.weight(1f).fillMaxHeight(), stacked = true)
                        TripRow(2, trips.trip2Km, Modifier.weight(1f).fillMaxHeight(), stacked = true)
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Figure("Today", units.distance(trip.todayKm * 1000, 1), Modifier.weight(1f).fillMaxHeight().padding(horizontal = 10.dp))
                        Figure("Since fill-up", units.distance(trip.sinceRefuelKm * 1000, 1), Modifier.weight(1f).fillMaxHeight().padding(horizontal = 10.dp))
                    }
                }
            }
            NextFuel(data, Modifier.fillMaxWidth().height(46.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FuelReset(Modifier.weight(1f), short = true)
                Column(Modifier.weight(1f)) {
                    if (onTrackToo) FuelOnTrackRow(data.nav, data.match, ahead, Modifier.heightIn(min = 44.dp).padding(ROW_BUTTON_SIDE), data.onFuel, Modifier.rowButton().clip(RoundedCornerShape(8.dp)))
                    TrackEndRow(data.nav, data.match, data.tracks, data.settings.timeLeft, Modifier.fillMaxWidth(), data::changeTime)
                }
            }
        }
    }
}

/** The next station on the track without its name; none: how far the range goes beyond the track's end. */
private fun onTrackFigure(data: UprightData, marginKm: Double?): String =
    data.nav?.nextFuel?.let { units.distance(it.distanceM, 1) }
        ?: marginKm?.let { "none, ${if (it >= 0) "+" else "−"}${units.fromKm(kotlin.math.abs(it)).roundToInt()}" } ?: "–"

/** Gauge, fuel left and range. [narrow]: the range beside the gauge. */
@Composable
private fun Tank(data: UprightData, narrow: Boolean, modifier: Modifier) {
    val trip by FuelTrip.state.collectAsState()
    val g = trip.gauge
    val color = rangeColor(data.fuelAhead, g.zone)
    val share = if (g.tankL > 0) (g.leftL / g.tankL).toFloat().coerceIn(0f, 1f) else 0f
    val left = units.volumeNumber(g.leftL, 1)
    // "~": the range is an estimate from tank size and consumption, not measured
    val range: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.Bottom) {
            if (g.bikeRangeKm == null) Text("~ ", color = color, fontSize = 22.sp, style = MapNumber, modifier = Modifier.alignByBaseline())
            Text("${units.fromKm(g.rangeKm).roundToInt()}", color = color, fontSize = 34.sp, lineHeight = 38.sp, style = MapNumber, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
            Text(" ${units.distanceUnit}", color = NorthstarColors.Muted, fontSize = 15.sp, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
        }
    }
    if (narrow) Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FuelScale(g.segments(), share, Modifier.weight(1f), middle = "$left ${units.volumeUnit}")
        range()
    } else Column(modifier, verticalArrangement = Arrangement.SpaceEvenly) {
        FuelScale(g.segments(), share, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(left, color = Color.White, fontSize = 30.sp, style = MapNumber, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
            Text(" ${units.volumeUnit}", color = NorthstarColors.Muted, fontSize = 15.sp, maxLines = 1, softWrap = false, modifier = Modifier.alignByBaseline())
            Spacer(Modifier.weight(1f).alignByBaseline())
            Box(Modifier.alignByBaseline()) { range() }
        }
    }
}

/** What is left of the followed track by surface, and the arrival or the time left (a tap changes it). */
@Composable
private fun Left(data: UprightData, modifier: Modifier) {
    val ahead = trackAhead(data.nav, data.tracks)
    val tap = if (ahead == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = END_LABEL, onClick = data::changeTime)
    Column(modifier.box().then(tap).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
        if (ahead == null) Text("No track followed", color = NorthstarColors.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        else SurfaceLeft(ahead, data.settings.timeLeft)
    }
}

/** The station that matters: the nearest one if there is none nearer on the track (a tap opens its info), else the next on the track. */
@Composable
private fun NextFuel(data: UprightData, modifier: Modifier) {
    val trip by FuelTrip.state.collectAsState()
    val inside = Modifier.padding(horizontal = 10.dp)
    val nearest = data.nearestFuel
    Row(modifier.box(), verticalAlignment = Alignment.CenterVertically) {
        if (nearest != null) FuelNearbyRow(nearest, trip.gauge.rangeKm, data.screenUpDeg, data.onFuel, Modifier.fillMaxSize().then(inside))
        else FuelOnTrackRow(data.nav, data.match, data.fuelAhead, Modifier.fillMaxSize().then(inside), data.onFuel)
    }
}

/** Phone in portrait: no room for "Map" in the button bar, this is on the map instead. "Home" leads back. */
@Composable
internal fun WholeMapButton(modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.size(56.dp).depth(shape, NorthstarColors.MapCard).clip(shape).clickable(role = Role.Button, onClickLabel = "Whole map", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(NorthstarIcons.Expand, "Whole map", tint = Color.White, modifier = Modifier.size(28.dp)) }
}
