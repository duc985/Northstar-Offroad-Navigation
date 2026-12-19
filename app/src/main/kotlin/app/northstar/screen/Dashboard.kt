package app.northstar.screen

import app.northstar.core.units
import app.northstar.obd.ObdHub
import app.northstar.obd.ObdLink
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.northstar.ui.depth
import app.northstar.ui.GearButton
import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.FuelSegment
import app.northstar.core.FuelZone
import app.northstar.core.nav.EtaEstimator
import app.northstar.core.nav.FuelLevel
import app.northstar.core.nav.NavState
import app.northstar.core.nav.TrackMatch
import app.northstar.fuel.FuelTrip
import app.northstar.fuel.TripMeters
import app.northstar.location.NavService
import app.northstar.ui.CurveShape
import app.northstar.ui.DirectionArrow
import app.northstar.ui.GpsQuality
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SettingsSection
import app.northstar.ui.MapNumber
import app.northstar.ui.MenuPage
import app.northstar.ui.curveDistance
import app.northstar.ui.curveLabel
import app.northstar.ui.distance
import app.northstar.ui.severityColor
import java.util.Locale
import kotlin.math.roundToInt

/** Height of the rev bar plus the button bar under the dashboard. */
private val PANEL_SHAPE = RoundedCornerShape(16.dp)
private const val NO_VALUE = "–"

private fun Modifier.panel(color: Color = NorthstarColors.Tile) =
    depth(PANEL_SHAPE, color)

/**
 * The dashboard's panels right of the map: speed in the middle (with clock, heading and the next
 * curve or the way back to the track), the fuel estimate on the right.
 */
@Composable
internal fun DashPanels(
    nav: NavState?, gps: GpsStatus, tracks: TrackController, showGps: Boolean, statusLine: Boolean, screenUpDeg: () -> Float, onSettings: (SettingsSection?) -> Unit, modifier: Modifier,
    /** Off track: a tap on the red guidance box routes back to the track (riding aid); null = not offered. */
    onBackToTrack: (() -> Unit)? = null,
) {
    val match = nav?.match?.takeIf { tracks.activeKey != null }
    val ok = gps.gpsOk && nav != null
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpeedPanel(nav.takeIf { ok }, match, gps, showGps, statusLine, screenUpDeg, { onSettings(SettingsSection.DASHBOARD) }, Modifier.weight(0.42f).fillMaxHeight(), onBackToTrack)
        FuelPanel(nav, match, tracks, { onSettings(SettingsSection.FUEL) }, Modifier.weight(0.58f).fillMaxHeight())
    }
}

// ---------------------------------------------------------------- speed

@Composable
private fun SpeedPanel(nav: NavState?, match: TrackMatch?, gps: GpsStatus, showGps: Boolean, statusLine: Boolean, screenUpDeg: () -> Float, onSettings: () -> Unit, modifier: Modifier, onBackToTrack: (() -> Unit)? = null) {
    BoxWithConstraints(modifier.panel().padding(12.dp)) {
        val h = maxHeight
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            ClockLine(gps, if (showGps) GpsQuality(nav != null, nav?.fix?.accuracyM) else null, statusLine, onSettings)
            Spacer(Modifier.weight(1f))
            // Compass above the speed, engine values right below it (the line keeps its height without a heading)
            val heading = nav?.let { it.display.headingDeg ?: it.fix.bearingDeg }
            Text(heading?.let { "${cardinal(it)}  ${it.roundToInt() % 360}°" } ?: NO_VALUE, color = Color.White, fontSize = 24.sp, style = MapNumber, maxLines = 1)
            Text(nav?.let { "${units.speed(it.speedMps)}" } ?: NO_VALUE, color = Color.White, fontSize = (h.value * 0.24f).coerceIn(56f, 140f).sp, style = MapNumber, maxLines = 1)
            // Engine fault (OBD2) at the left, right above the temperature scale; the unit stays centered
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(if (nav?.fix?.simulated == true) "${units.speedUnit} · SIM" else units.speedUnit, color = NorthstarColors.Muted, fontSize = 16.sp)
                app.northstar.obd.EngineFaultLight(Modifier.align(Alignment.CenterStart))
            }
            EngineLine(Modifier.fillMaxWidth())
            Spacer(Modifier.weight(1f))
            Guidance(nav, match, screenUpDeg, Modifier.fillMaxWidth().height((h * 0.3f).coerceIn(84.dp, 140.dp)), onBackToTrack)
        }
    }
}

/**
 * Coolant temperature and battery voltage from the OBD2 adapter, under the speed; "–" while it is not connected.
 * Over 105 °C the temperature blinks red; the voltage is red below 12.0 V or above 15.0 V (charging regulator /
 * battery failing).
 */
@Composable
private fun EngineLine(modifier: Modifier) {
    val obd by ObdHub.state.collectAsState()
    val connected = obd.link == ObdLink.CONNECTED
    val coolant = obd.coolantC.takeIf { connected }
    val volts = obd.volts.takeIf { connected }
    val hot = coolant != null && coolant > HOT_C
    val alpha = if (hot) rememberInfiniteTransition(label = "hot").animateFloat(
        1f, 0.15f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "blink",
    ).value else 1f
    Row(modifier) {
        // Colored scale C → H with the thermometer (screen/DashGauges.kt)
        CoolantScale(coolant?.toDouble(), coolant?.let { units.temperature(it) }, hot, alpha, Modifier.weight(1.5f).padding(end = 10.dp))
        EngineValue("Battery", volts?.let { String.format(Locale.US, "%.1f V", it) }, volts != null && (volts < 12.0 || volts > 15.0), Modifier.weight(1f))
    }
}

@Composable
private fun EngineValue(label: String, value: String?, alarm: Boolean, modifier: Modifier, alpha: Float = 1f) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value ?: NO_VALUE, color = (if (alarm) NorthstarColors.Danger else if (value == null) NorthstarColors.Muted else Color.White).copy(alpha = alpha),
            fontSize = 26.sp, style = MapNumber, maxLines = 1,
        )
        Text(label, color = NorthstarColors.Muted, fontSize = 14.sp, maxLines = 1)
    }
}


/**
 * Clock and battery in their own scope: they tick every second without recomposing the panel. With the
 * status line on ([TopStatusBar] shows them at the top of the screen) only the gear is left here.
 */
@Composable
private fun ClockLine(gps: GpsStatus, quality: GpsQuality?, statusLine: Boolean, onSettings: () -> Unit) {
    val (level, charging) = gps.battery
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (statusLine) { Spacer(Modifier.weight(1f)); GearButton("Dashboard settings", onClick = onSettings); return@Row }
        // "6:41 PM" with a small "PM", so it is no wider than "18:41"
        val clock = units.clock(gps.nowMs)
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                append(clock.substringBefore(' '))
                if (' ' in clock) withStyle(androidx.compose.ui.text.SpanStyle(fontSize = 12.sp)) { append(" " + clock.substringAfter(' ')) }
            },
            color = Color.White, fontSize = 20.sp, style = MapNumber, maxLines = 1,
        )
        // GPS quality, else the battery (both together don't fit beside the clock and the gear); it takes the room
        // left and is cut rather than pushing the gear out ("12:40 PM" is much wider than "12:40")
        val side = Modifier.weight(1f).padding(start = 8.dp)
        when {
            quality != null -> Text(quality.text, color = quality.color, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = side)
            level != null -> Text("$level %${if (charging) " ⚡" else ""}", color = NorthstarColors.Muted, fontSize = 15.sp, maxLines = 1, textAlign = TextAlign.End, modifier = side)
            else -> Spacer(side)
        }
        GearButton("Dashboard settings", Modifier.padding(start = 6.dp), onClick = onSettings)
    }
}

/** Next curve with its shape – or, off the track, red with the arrow back to it. */
@Composable
private fun Guidance(nav: NavState?, match: TrackMatch?, screenUpDeg: () -> Float, modifier: Modifier, onBackToTrack: (() -> Unit)? = null) {
    val off = match?.offTrack == true
    // Off track: a tap routes back to the track (riding aid, screen/RidingAids.kt)
    val back = onBackToTrack?.takeIf { off }
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (off) Color(0xF0C62828) else NorthstarColors.Raised)
            .then(if (back != null) Modifier.clickable(role = Role.Button, onClickLabel = "Back to track", onClick = back) else Modifier)
            .padding(8.dp),
    ) {
        val h = maxHeight
        val curve = nav?.nextCurve?.takeIf { match != null }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                off -> {
                    DirectionArrow({ (match!!.bearingToTrackDeg - screenUpDeg()).toFloat() }, Color.White, Modifier.size(h * 0.85f))
                    Column {
                        Text(distance(match!!.distanceToTrackM), color = Color.White, fontSize = 28.sp, style = MapNumber, maxLines = 1)
                        Text(if (back != null) "to track · tap: back ›" else "to track", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                curve != null -> {
                    val color = severityColor(curve.curve.severity)
                    CurveShape(curve.curve, color, Modifier.size(h * 0.75f))
                    Column {
                        Text(curveDistance(curve.distanceM), color = Color.White, fontSize = 28.sp, style = MapNumber, maxLines = 1, softWrap = false)
                        Text(curveLabel(curve.curve), color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    }
                }
                else -> Text(
                    when { nav == null -> "Waiting for GPS"; match == null -> "No track followed"; else -> "Straight on" },
                    color = NorthstarColors.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- fuel

/**
 * Fuel estimate: tank gauge, fuel left and range from the kilometers since the last fill-up, today's
 * kilometers, Trip 1 / Trip 2, the next station on the track and the arrival. Tank size and consumption are set
 * here (gear), "Reset" (after a fill-up) asks once before it resets.
 */
@Composable
private fun FuelPanel(nav: NavState?, match: TrackMatch?, tracks: TrackController, onSettings: () -> Unit, modifier: Modifier) {
    val trip by FuelTrip.state.collectAsState()
    val g = trip.gauge
    var confirm by remember { mutableStateOf(false) }
    val eta = remember { EtaEstimator() }
    LaunchedEffect(nav?.fix?.receivedAtMs) { nav?.let { eta.update(it.speedMps, it.fix.receivedAtMs) } }
    val fuel = nav?.nextFuel?.takeIf { match != null }
    // "Next fuel": the next station on the track (or the track's end without one) against the range (core FuelCheck)
    val ahead = if (match != null) fuelAhead(nav, tracks, g.rangeKm) else null
    // Red: less than 50 km left, or the range doesn't reach the next station on the track; yellow up to half the tank
    val level = if (ahead?.level == FuelLevel.SHORT) NorthstarColors.Danger else zoneColor(g.zone)

    Column(modifier.panel().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("FUEL", color = NorthstarColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.weight(1f))
            Text("${units.volume(g.tankL, if (units.gallons) 1 else 0)} · ${units.consumption(g.litersPer100Km)}", color = NorthstarColors.Muted, fontSize = 13.sp)
            GearButton("Tank and consumption", Modifier.padding(start = 6.dp), onClick = onSettings)
        }
        // Gauge: pump, range left in segments of 50 km with a marker at the fill level, E / F (screen/DashGauges.kt)
        FuelScale(g.segments(), if (g.tankL > 0) (g.leftL / g.tankL).toFloat().coerceIn(0f, 1f) else 0f, Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.Bottom) {
            Text(units.volumeNumber(g.leftL, 1), color = Color.White, fontSize = 40.sp, style = MapNumber)
            Text(" ${units.volumeUnit}", color = NorthstarColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 7.dp))
            Spacer(Modifier.weight(1f))
            Text("${units.fromKm(g.rangeKm).roundToInt()}", color = level, fontSize = 40.sp, style = MapNumber)
            Text(" ${units.distanceUnit} range", color = NorthstarColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 7.dp))
        }
        InfoRow("Since fill-up", units.distance(trip.sinceRefuelKm * 1000, 1))
        InfoRow("Today", units.distance(trip.todayKm * 1000, 1))
        // Trip 1 / Trip 2: tap once, then tap "Reset?" to set it back to 0 (screen/TripRow.kt)
        val trips by TripMeters.state.collectAsState()
        TripRow(1, trips.trip1Km)
        TripRow(2, trips.trip2Km)
        // Next fuel: distance (+ detour off the track) and what is left of the range there; green/amber/red
        InfoRow(
            "Next fuel" + (fuel?.item?.name?.let { " · $it" } ?: if (ahead != null) " · none on track" else ""),
            when {
                fuel != null -> units.distance(fuel.distanceM, 1) + (if (fuel.offsetM >= 100) " +${fmt(units.fromKm(fuel.offsetM / 1000), 1)}" else "") +
                    (ahead?.let { "  ${if (it.marginKm >= 0) "+" else "−"}${units.fromKm(kotlin.math.abs(it.marginKm)).roundToInt()}" } ?: "")
                ahead != null -> "${if (ahead.marginKm >= 0) "+" else "−"}${units.fromKm(kotlin.math.abs(ahead.marginKm)).roundToInt()} ${units.distanceUnit} at end"
                else -> NO_VALUE
            },
            valueColor = when (ahead?.level) {
                FuelLevel.SHORT -> NorthstarColors.Danger
                FuelLevel.TIGHT -> NorthstarColors.Warn
                FuelLevel.OK -> NorthstarColors.Trail
                null -> Color.White
            },
        )
        val secs = match?.let { eta.secondsFor(it.remainingM) }
        InfoRow(
            "Track end" + (match?.let { " · ${units.distance(it.remainingM, 0)}" } ?: ""),
            secs?.let { units.clock(System.currentTimeMillis() + it.toLong() * 1000) } ?: NO_VALUE,
        )
        Spacer(Modifier.weight(1f))
        if (confirm) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WideButton("Cancel", NorthstarColors.Raised, Color.White, Modifier.weight(1f)) { confirm = false }
                WideButton("Reset – tank full", NorthstarColors.Trail, NorthstarColors.Night, Modifier.weight(1f)) { FuelTrip.refuel(); confirm = false }
            }
        } else {
            WideButton("Reset", NorthstarColors.Raised, Color.White) { confirm = true }
        }
    }
}

internal fun zoneColor(zone: FuelZone) = when (zone) {
    FuelZone.RED -> NorthstarColors.Danger
    FuelZone.YELLOW -> NorthstarColors.Warn
    FuelZone.GREEN -> NorthstarColors.Trail
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = Color.White) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = NorthstarColors.Muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}


@Composable
private fun PanelIcon(icon: ImageVector, description: String, active: Boolean, size: Dp = 44.dp, onClick: () -> Unit) {
    Box(
        Modifier.padding(start = 6.dp).size(size).clip(RoundedCornerShape(12.dp))
            .background(if (active) MaterialTheme.colorScheme.primary else NorthstarColors.Raised)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (active) MaterialTheme.colorScheme.onPrimary else Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
private fun WideButton(text: String, color: Color, textColor: Color, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Box(
        modifier.height(56.dp).depth(RoundedCornerShape(14.dp), color).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}


private fun cardinal(deg: Double): String =
    listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((deg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]

private fun fmt(v: Double, decimals: Int): String = String.format(Locale.US, "%.${decimals}f", v)
