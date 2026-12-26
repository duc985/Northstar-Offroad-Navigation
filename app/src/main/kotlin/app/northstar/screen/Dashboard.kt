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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.FuelSegment
import app.northstar.core.FuelZone
import app.northstar.core.nav.FuelLevel
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NearestFuel
import app.northstar.core.nav.TrackMatch
import app.northstar.core.obd.CoolantWarning
import app.northstar.fuel.FuelTrip
import app.northstar.fuel.TripMeters
import app.northstar.location.NavService
import app.northstar.ui.CurveShape
import app.northstar.ui.DirectionArrow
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
private val FUEL_ROWS = ShrinkingGaps(8.dp)
/** Height all rows of the fuel panel need with the next and the nearest fuel station. */
private val ALL_FUEL_ROWS_HEIGHT = 365.dp

private fun Modifier.panel(color: Color = NorthstarColors.Tile) =
    depth(PANEL_SHAPE, color)

/**
 * The dashboard's panels right of the map: speed in the middle (heading, the next curve or the way back to the track,
 * coolant and battery), the fuel estimate on the right. Clock and GPS are in the status line at the top (TopStatusBar).
 */
@Composable
internal fun DashPanels(
    nav: NavState?, gps: GpsStatus, tracks: TrackController, coolantWarnC: Int, screenUpDeg: () -> Float, onSettings: (SettingsSection?) -> Unit, modifier: Modifier,
    /** Off track: a tap on the red guidance box routes back to the track (riding aid); null = not offered. */
    onBackToTrack: (() -> Unit)? = null,
    /** The nearest fuel station (riding aid), a tap opens its info; with a followed track only if nearer than the next one on it. */
    nearestFuel: NearestFuel? = null, onFuel: (FuelStation) -> Unit = {},
) {
    val match = nav?.match?.takeIf { tracks.activeKey != null }
    val ok = gps.gpsOk && nav != null
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpeedPanel(nav.takeIf { ok }, match, coolantWarnC, screenUpDeg, { onSettings(SettingsSection.DASHBOARD) }, Modifier.weight(0.42f).fillMaxHeight(), onBackToTrack)
        FuelPanel(nav, match, tracks, { onSettings(SettingsSection.FUEL) }, Modifier.weight(0.58f).fillMaxHeight(), nearestFuel, screenUpDeg, onFuel)
    }
}

// ---------------------------------------------------------------- speed

/** Heading (gear at its right), speed, the next curve / way back to the track, then coolant, battery and the engine light. */
@Composable
private fun SpeedPanel(
    nav: NavState?, match: TrackMatch?, coolantWarnC: Int, screenUpDeg: () -> Float, onSettings: () -> Unit, modifier: Modifier,
    onBackToTrack: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier.panel().padding(12.dp)) {
        val h = maxHeight
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Compass centered, the gear at the right (the line keeps its height without a heading)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val heading = nav?.let { it.display.headingDeg ?: it.fix.bearingDeg }
                Text(heading?.let { "${cardinal(it)}  ${it.roundToInt() % 360}°" } ?: NO_VALUE, color = Color.White, fontSize = 24.sp, style = MapNumber, maxLines = 1)
                GearButton("Dashboard settings", Modifier.align(Alignment.CenterEnd), onClick = onSettings)
            }
            Spacer(Modifier.weight(1f))
            Text(nav?.let { "${units.speed(it.speedMps)}" } ?: NO_VALUE, color = Color.White, fontSize = (h.value * 0.24f).coerceIn(56f, 140f).sp, style = MapNumber, maxLines = 1)
            Text(if (nav?.fix?.simulated == true) "${units.speedUnit} · SIM" else units.speedUnit, color = NorthstarColors.Muted, fontSize = 16.sp)
            Spacer(Modifier.weight(1f))
            Guidance(nav, match, screenUpDeg, Modifier.fillMaxWidth().height((h * 0.3f).coerceIn(84.dp, 140.dp)), onBackToTrack)
            EngineLine(coolantWarnC, Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}

/**
 * Coolant temperature and battery voltage from the OBD2 adapter as plain values with their symbols, the engine light
 * (OBD2 fault memory) centered below them; "–" while the adapter is not connected. Coolant: blue below [COLD_C] (still cold),
 * red and blinking from the rider's [coolantWarnC] on (Settings › OBD2). Battery: red below [LOW_V] or above [HIGH_V] (battery failing / charging regulator).
 */
@Composable
private fun EngineLine(coolantWarnC: Int, modifier: Modifier) {
    val obd by ObdHub.state.collectAsState()
    val connected = obd.link == ObdLink.CONNECTED
    val coolant = obd.coolantC.takeIf { connected }
    val volts = obd.volts.takeIf { connected }
    var warned by remember { mutableStateOf(false) }
    val hot = CoolantWarning.isHot(coolant, coolantWarnC, warned)
    SideEffect { warned = hot }
    val alpha = if (hot) rememberInfiniteTransition(label = "hot").animateFloat(
        1f, 0.15f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "blink",
    ).value else 1f
    val coolantColor = when {
        coolant == null -> NorthstarColors.Muted
        hot -> NorthstarColors.Danger
        coolant < COLD_C -> GAUGE_BLUE
        else -> Color.White
    }
    val voltColor = when {
        volts == null -> NorthstarColors.Muted
        volts < LOW_V || volts > HIGH_V -> NorthstarColors.Danger
        else -> Color.White
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            EngineValue(NorthstarIcons.Thermometer, "Coolant", coolant?.let { units.temperature(it) }, coolantColor.copy(alpha = alpha), Modifier.weight(1f))
            EngineValue(NorthstarIcons.Battery, "Battery", volts?.let { String.format(Locale.US, "%.1f V", it) }, voltColor, Modifier.weight(1f))
        }
        // Engine light centered below the two values
        app.northstar.obd.EngineFaultLight()
    }
}

/** Coolant below this is still cold (blue). */
private const val COLD_C = 60.0
/** Battery voltage outside [LOW_V, HIGH_V] is red. */
private const val LOW_V = 12.5
private const val HIGH_V = 14.7

@Composable
private fun EngineValue(icon: ImageVector, description: String, value: String?, color: Color, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, description, tint = color, modifier = Modifier.size(26.dp))
        Text(value ?: NO_VALUE, color = color, fontSize = 26.sp, style = MapNumber, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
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
 * kilometers, Trip 1 / Trip 2, the next station on the track, the nearest one (without a track, or nearer than that) and the arrival.
 * Tank size and consumption are set here (gear), "Reset" (after a fill-up) asks once before it resets.
 */
@Composable
private fun FuelPanel(
    nav: NavState?, match: TrackMatch?, tracks: TrackController, onSettings: () -> Unit, modifier: Modifier,
    nearestFuel: NearestFuel?, screenUpDeg: () -> Float, onFuel: (FuelStation) -> Unit,
) {
    val trip by FuelTrip.state.collectAsState()
    val g = trip.gauge
    var confirm by remember { mutableStateOf(false) }
    val fuel = nav?.nextFuel?.takeIf { match != null }
    // "Next fuel": the next station on the track (or the track's end without one) against the range (core FuelCheck)
    val ahead = if (match != null) fuelAhead(nav, tracks, g.rangeKm) else null
    // Red: less than 50 km left, or the range doesn't reach the next station on the track; yellow up to half the tank
    val level = if (ahead?.level == FuelLevel.SHORT) NorthstarColors.Danger else zoneColor(g.zone)

    Column(modifier.panel().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // "Reset" below always has its full height; the rows share what is left
        BoxWithConstraints(Modifier.weight(1f)) {
        // Both fuel rows are one more than usual: without the room for it, the least needed row makes way, not the last one
        val roomForAll = nearestFuel == null || match == null || maxHeight >= ALL_FUEL_ROWS_HEIGHT
        Column(Modifier.fillMaxSize(), verticalArrangement = FUEL_ROWS) {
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
                // "~": the range is an estimate from tank size and consumption, not measured
                Text("~ ", color = level, fontSize = 28.sp, style = MapNumber, modifier = Modifier.padding(bottom = 4.dp))
                Text("${units.fromKm(g.rangeKm).roundToInt()}", color = level, fontSize = 40.sp, style = MapNumber)
                Text(" ${units.distanceUnit} range", color = NorthstarColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 7.dp))
            }
            if (roomForAll) InfoRow(NorthstarIcons.Fuel, "Since fill-up", units.distance(trip.sinceRefuelKm * 1000, 1))
            InfoRow(NorthstarIcons.Calendar, "Today", units.distance(trip.todayKm * 1000, 1))
            // Trip 1 / Trip 2: tap once, then tap "Reset?" to set it back to 0 (screen/TripRow.kt)
            val trips by TripMeters.state.collectAsState()
            TripRow(1, trips.trip1Km)
            TripRow(2, trips.trip2Km)
            // Nearest: straight distance with its direction ("direct" beside the distance along the track)
            if (nearestFuel != null) InfoRow(
                NorthstarIcons.Fuel, (if (match != null) "Nearest, direct" else "Nearest fuel") + (nearestFuel.station.name?.let { " · $it" } ?: ""), units.shortDistance(nearestFuel.distanceM),
                valueColor = fuelColor(nearestFuel.level(g.rangeKm)), modifier = Modifier.clickable(role = Role.Button) { onFuel(nearestFuel.station) },
                arrow = { (nearestFuel.bearingDeg - screenUpDeg()).toFloat() },
            )
            // Next fuel: distance (+ detour off the track); green/amber/red = what is left of the range there
            if (nearestFuel == null || match != null) InfoRow(
                NorthstarIcons.Fuel, "Next fuel" + (fuel?.item?.name?.let { " · $it" } ?: if (ahead != null) " · none on track" else ""),
                when {
                    // Distance on the track, plus the detour off it; whether the range reaches it shows in the color
                    fuel != null -> units.distance(fuel.distanceM, 1) + (if (fuel.offsetM >= 100) " +${units.distance(fuel.offsetM, 1)}" else "")
                    ahead != null -> "${if (ahead.marginKm >= 0) "+" else "−"}${units.fromKm(kotlin.math.abs(ahead.marginKm)).roundToInt()} ${units.distanceUnit} at end"
                    else -> NO_VALUE
                },
                valueColor = fuelColor(ahead?.level),
            )
            InfoRow(
                NorthstarIcons.Flag, "Track end" + (match?.let { " · ${units.distance(it.remainingM, 0)}" } ?: ""),
                match?.let { trackAhead(nav, tracks)?.arrival } ?: NO_VALUE,
            )
        }
        }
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
private fun InfoRow(
    icon: ImageVector, label: String, value: String, valueColor: Color = Color.White, modifier: Modifier = Modifier,
    /** Direction to it, clockwise from the top of the screen (read in the draw phase). */
    arrow: (() -> Float)? = null,
) {
    // A label too long for its line (name of a fuel station) gets two smaller ones, hardly higher than the value next to it
    var long by remember(label) { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Text(
            label, color = NorthstarColors.Muted, fontSize = if (long) 13.sp else 16.sp, lineHeight = if (long) 14.sp else TextUnit.Unspecified,
            maxLines = if (long) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 6.dp),
            onTextLayout = { if (!long && it.isLineEllipsized(0)) long = true },
        )
        arrow?.let { DirectionArrow(it, valueColor, Modifier.padding(end = 8.dp).size(18.dp)) }
        Text(value, color = valueColor, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}


/** Small gray symbol in front of a fuel panel row (decorative: the label next to it says the same). */
@Composable
internal fun RowIcon(icon: ImageVector) {
    Icon(icon, null, tint = NorthstarColors.Muted, modifier = Modifier.padding(end = 10.dp).size(20.dp))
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
