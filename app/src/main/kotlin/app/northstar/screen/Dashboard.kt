package app.northstar.screen

import androidx.compose.foundation.layout.heightIn
import app.northstar.core.nav.FuelNotice
import app.northstar.ui.accentColors
import app.northstar.ui.ThenRow
import app.northstar.ui.CurveSign
import app.northstar.ui.FitText
import app.northstar.ui.frameAround
import app.northstar.ui.FocusInk
import app.northstar.ui.buttonFace
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import app.northstar.ui.shrinkToFit
import app.northstar.ui.depth
import app.northstar.ui.GearButton
import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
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
import app.northstar.core.nav.FuelAhead
import app.northstar.core.nav.FuelLevel
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NearestFuel
import app.northstar.core.nav.TrackMatch
import app.northstar.core.obd.CoolantWarning
import app.northstar.fuel.FuelTrip
import app.northstar.fuel.TripMeters
import app.northstar.core.TripMarks
import androidx.compose.runtime.MutableState
import app.northstar.location.NavService
import app.northstar.ui.RoundaboutSymbol
import app.northstar.ui.roundaboutLabel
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
/** Height all rows of the fuel panel need with both fuel stations; more for each name that takes two lines ([InfoRow]). */
private val ALL_FUEL_ROWS_HEIGHT = 373.dp
/** So much higher than its row is the fuel warning. */
private val NOTICE_EXTRA = 26.dp
private val LONG_NAME_HEIGHT = 14.dp

internal fun Modifier.panel(color: Color = NorthstarColors.Tile) =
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
    /** The next fuel on the track against the range, and the warning if it is on. */
    fuelAhead: FuelAhead? = null, notice: FuelNotice? = null, /** The time left instead of the arrival, a tap changes it. */ timeLeft: Boolean = false, onTime: () -> Unit = {},
) {
    val match = nav?.match?.takeIf { tracks.activeKey != null }
    val ok = gps.gpsOk && nav != null
    // A group of its own for the remote's frame: left and right stay in the panels
    Row(modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpeedPanel(nav.takeIf { ok }, match, coolantWarnC, screenUpDeg, { onSettings(SettingsSection.DASHBOARD) }, Modifier.weight(0.42f).fillMaxHeight(), onBackToTrack)
        FuelPanel(nav, match, tracks, { onSettings(SettingsSection.FUEL) }, Modifier.weight(0.58f).fillMaxHeight(), nearestFuel, screenUpDeg, onFuel, fuelAhead, notice, timeLeft, onTime)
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
                Row {
                    if (heading != null) Text(cardinal(heading) + "  ", color = accentColors.ink, fontSize = 24.sp, style = MapNumber, maxLines = 1)
                    Text(heading?.let { "${it.roundToInt() % 360}°" } ?: NO_VALUE, color = Color.White, fontSize = 24.sp, style = MapNumber, maxLines = 1)
                }
                GearButton("Dashboard settings", Modifier.align(Alignment.CenterEnd).notFramed(), onClick = onSettings)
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
internal fun EngineLine(coolantWarnC: Int, modifier: Modifier, /** One below the other, the light beside them (portrait). */ stacked: Boolean = false) {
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
    val coolantText = coolant?.let { units.temperature(it) }
    val voltText = volts?.let { String.format(Locale.US, "%.1f V", it) }
    if (stacked) Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            EngineValue(NorthstarIcons.Thermometer, "Coolant", coolantText, coolantColor.copy(alpha = alpha), Modifier, small = true)
            EngineValue(NorthstarIcons.Battery, "Battery", voltText, voltColor, Modifier, small = true)
        }
        app.northstar.obd.EngineFaultLight(Modifier.size(44.dp))
    } else Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Half the panel each, both values the same size: smaller, never cut
            val room = with(LocalDensity.current) { (maxWidth / 2 - ENGINE_ICON - ENGINE_GAP * 2).toPx() }
            val measurer = rememberTextMeasurer()
            val base = LocalTextStyle.current.merge(MapNumber)
            val k = shrinkToFit { k ->
                listOfNotNull(coolantText, voltText).all { measurer.measure(it, base.copy(fontSize = ENGINE_FONT * k), softWrap = false, maxLines = 1).size.width + 1 <= room }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                EngineValue(NorthstarIcons.Thermometer, "Coolant", coolantText, coolantColor.copy(alpha = alpha), Modifier.weight(1f), font = ENGINE_FONT * k)
                EngineValue(NorthstarIcons.Battery, "Battery", voltText, voltColor, Modifier.weight(1f), font = ENGINE_FONT * k)
            }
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
private val ENGINE_FONT = 26.sp
private val ENGINE_ICON = 26.dp
private val ENGINE_GAP = 6.dp

@Composable
private fun EngineValue(icon: ImageVector, description: String, value: String?, color: Color, modifier: Modifier, small: Boolean = false, font: TextUnit = 19.sp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, description, tint = color, modifier = Modifier.size(if (small) 18.dp else ENGINE_ICON))
        Text(value ?: NO_VALUE, color = color, fontSize = font, style = MapNumber, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = if (small) 4.dp else ENGINE_GAP))
    }
}

private val SMALL_LABEL = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)

private val THEN_FROM_HEIGHT = 104.dp
private val THEN_FROM_WIDTH = 300.dp
private val THEN_HEIGHT = 38.dp
private val THEN_WIDTH = 64.dp

/** Next curve or roundabout with its shape – or, off the track, red with the arrow back to it. */
@Composable
internal fun Guidance(
    nav: NavState?, match: TrackMatch?, screenUpDeg: () -> Float, modifier: Modifier, onBackToTrack: (() -> Unit)? = null,
    figure: TextUnit = 28.sp, /** A phone: short words, small symbol. */ narrow: Boolean = false,
) {
    val off = match?.offTrack == true
    // Off track: a tap routes back to the track (riding aid, screen/RidingAids.kt)
    val back = onBackToTrack?.takeIf { off }
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (off) Color(0xF0C62828) else NorthstarColors.Inset)
            .then(if (back != null) Modifier.clickable(role = Role.Button, onClickLabel = "Back to track", onClick = back) else Modifier)
            .padding(8.dp),
    ) {
        val h = maxHeight
        val curve = nav?.nextCurve?.takeIf { match != null }
        val round = nav?.nextRoundabout?.takeIf { match != null && it.isFirst(nav.nextCurve) }
        val roundSymbol = if (narrow) minOf(h, maxWidth * 0.36f) else h * 0.98f
        val roundRoom = maxWidth - roundSymbol - (if (narrow) 6.dp else 10.dp)
        // The curve right after it: below where there is height for it, else at the side; a phone has room for neither
        val then = nav?.afterCurve?.takeIf { curve != null && !off && !narrow && round == null }
        val below = then != null && h >= THEN_FROM_HEIGHT
        val beside = then != null && !below && maxWidth >= THEN_FROM_WIDTH
        val main = if (below) h - THEN_HEIGHT else h
        // Better smaller than cut: a distance without its unit would mislead
        val symbol = minOf(main * if (off) 0.85f else 1f, maxWidth * if (narrow) 0.3f else 0.38f)
        val gap = if (narrow) 6.dp else 10.dp
        val room = maxWidth - symbol - gap - if (beside) THEN_WIDTH + gap else 0.dp
        if (below) ThenRow(units.shortDistance(then.distanceM), Modifier.align(Alignment.BottomStart).height(THEN_HEIGHT - 5.dp)) { CurveSign(then.curve, Modifier.size(it)) }
        Row(Modifier.fillMaxWidth().height(main), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            when {
                off -> {
                    DirectionArrow({ (match.bearingToTrackDeg - screenUpDeg()).toFloat() }, Color.White, Modifier.size(symbol))
                    Column {
                        FitText(distance(match.distanceToTrackM), Color.White, MapNumber.copy(fontSize = figure), room)
                        // Short where the long one would be cut
                        val long = "to track · tap: back ›"
                        val longFits = !narrow && with(LocalDensity.current) { rememberTextMeasurer().measure(long, LocalTextStyle.current.merge(SMALL_LABEL), softWrap = false, maxLines = 1).size.width.toDp() } <= room
                        FitText(if (back == null) "to track" else if (longFits) long else "tap: back ›", Color.White, SMALL_LABEL, room)
                    }
                }
                round != null -> {
                    val exit = shownExit(nav, round.pass)
                    RoundaboutSymbol(round.pass, exit, Modifier.size(roundSymbol))
                    Column {
                        FitText(curveDistance(round.distanceM), Color.White, MapNumber.copy(fontSize = figure), roundRoom)
                        FitText(roundaboutLabel(exit), NorthstarColors.Attention, SMALL_LABEL.copy(fontSize = if (narrow) 17.sp else 20.sp), roundRoom)
                    }
                }
                curve != null -> {
                    val color = severityColor(curve.curve.severity)
                    CurveSign(curve.curve, Modifier.size(symbol))
                    Column(if (beside) Modifier.weight(1f) else Modifier) {
                        FitText(curveDistance(curve.distanceM), Color.White, MapNumber.copy(fontSize = figure), room)
                        // The angle is in the shape too
                        if (narrow || below || beside) FitText(curveLabel(curve.curve).substringBeforeLast(' '), color, SMALL_LABEL, room)
                        else Text(curveLabel(curve.curve), color = color, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    }
                    if (beside) Column(Modifier.width(THEN_WIDTH), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("then", color = NorthstarColors.Muted, fontSize = 13.sp, lineHeight = 15.sp)
                        CurveSign(then.curve, Modifier.size(minOf(30.dp, h * 0.4f)))
                        FitText(units.shortDistance(then.distanceM), Color.White, TextStyle(fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold), THEN_WIDTH)
                    }
                }
                else -> Text(
                    when { nav == null -> "Waiting for GPS"; match == null -> if (nav.track != null) "…" else "No track followed"; else -> "Straight on" },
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
 * Tank size and consumption are set here (gear), "Reset" sets back the marked trips, or the tank (after a fill-up).
 */
@Composable
private fun FuelPanel(
    nav: NavState?, match: TrackMatch?, tracks: TrackController, onSettings: () -> Unit, modifier: Modifier,
    nearestFuel: NearestFuel?, screenUpDeg: () -> Float, onFuel: (FuelStation) -> Unit,
    ahead: FuelAhead?, notice: FuelNotice?, timeLeft: Boolean, onTime: () -> Unit,
) {
    val trip by FuelTrip.state.collectAsState()
    val marks = rememberTripMarks()
    val g = trip.gauge
    // Red: less than 50 km left, or the range doesn't reach the next station on the track; yellow up to half the tank
    val level = rangeColor(ahead, g.zone)

    Column(modifier.panel().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // "Reset" below always has its full height; the rows share what is left
        BoxWithConstraints(Modifier.weight(1f)) {
        // Both fuel rows are one more than usual: without the room for it, the least needed row makes way, not the last one
        var nearbyLong by remember { mutableStateOf(false) }
        var onTrackLong by remember { mutableStateOf(false) }
        val needed = ALL_FUEL_ROWS_HEIGHT + LONG_NAME_HEIGHT * listOf(nearbyLong, onTrackLong && notice == null).count { it } + (if (notice != null) NOTICE_EXTRA else 0.dp)
        val roomForAll = nearestFuel == null && notice == null || match == null || maxHeight >= needed
        Column(Modifier.fillMaxSize(), verticalArrangement = FUEL_ROWS) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("FUEL", color = NorthstarColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.weight(1f))
                Text("${units.volume(g.tankL, if (units.gallons) 1 else 0)} · ${units.consumption(g.litersPer100Km)}", color = NorthstarColors.Muted, fontSize = 13.sp)
                GearButton("Tank and consumption", Modifier.padding(start = 6.dp).notFramed(), onClick = onSettings)
            }
            // Gauge: pump, range left in segments of 50 km with a marker at the fill level, E / F (screen/DashGauges.kt)
            FuelScale(g.segments(), if (g.tankL > 0) (g.leftL / g.tankL).toFloat().coerceIn(0f, 1f) else 0f, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.Bottom) {
                Text(units.volumeNumber(g.leftL, 1), color = Color.White, fontSize = 40.sp, style = MapNumber)
                Text(" ${units.volumeUnit}", color = NorthstarColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 7.dp))
                Spacer(Modifier.weight(1f))
                // "~": the range is an estimate from tank size and consumption, not measured
                if (g.bikeRangeKm == null) Text("~ ", color = level, fontSize = 28.sp, style = MapNumber, modifier = Modifier.padding(bottom = 4.dp))
                Text("${units.fromKm(g.rangeKm).roundToInt()}", color = level, fontSize = 40.sp, style = MapNumber)
                Text(" ${units.distanceUnit} range", color = NorthstarColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 7.dp))
            }
            if (roomForAll) InfoRow(NorthstarIcons.Fuel, "Since fill-up", units.distance(trip.sinceRefuelKm * 1000, 1))
            InfoRow(NorthstarIcons.Calendar, "Today", units.distance(trip.todayKm * 1000, 1))
            // Trip 1 / Trip 2: a tap marks it for "Reset" below (screen/TripRow.kt); as high as two rows
            TripTiles(marks, Modifier.fillMaxWidth().height(64.dp))
            // Fuel nearby: straight distance with its direction (its info says so)
            if (nearestFuel != null) FuelNearbyRow(nearestFuel, g.rangeKm, screenUpDeg, onFuel, Modifier.padding(ROW_BUTTON_SIDE), Modifier.rowButton().clip(RoundedCornerShape(8.dp))) { nearbyLong = it }
            val open = nav?.nextFuel?.takeIf { match != null }?.let { f -> { onFuel(f.item) } }
            if (notice != null) FuelNoticeRow(notice, Modifier.fillMaxWidth(), open)
            else if (nearestFuel == null || match != null) FuelOnTrackRow(nav, match, ahead, Modifier.padding(ROW_BUTTON_SIDE), onFuel, Modifier.rowButton().clip(RoundedCornerShape(8.dp))) { onTrackLong = it }
            TrackEndRow(nav, match, tracks, timeLeft, Modifier.fillMaxWidth().heightIn(min = 40.dp), onTime)
        }
        }
        FuelReset(Modifier.fillMaxWidth(), marks)
    }
}

/** Red: less than 50 km left, or the range doesn't reach the next station on the track; yellow up to half the tank. */
internal fun rangeColor(ahead: FuelAhead?, zone: FuelZone) = if (ahead?.level == FuelLevel.SHORT) NorthstarColors.Danger else zoneColor(zone)

/** The nearest station in a straight line with its direction; a tap opens its info. */
@Composable
internal fun FuelNearbyRow(
    nearest: NearestFuel, rangeKm: Double, screenUpDeg: () -> Float, onFuel: (FuelStation) -> Unit, modifier: Modifier = Modifier, /** Around the area to tap. */ outside: Modifier = Modifier, onLong: ((Boolean) -> Unit)? = null,
) = InfoRow(
    NorthstarIcons.Fuel, "Fuel nearby" + (nearest.station.name?.let { " · $it" } ?: ""), units.shortDistance(nearest.distanceM),
    valueColor = fuelColor(nearest.level(rangeKm)), modifier = outside.clickable(role = Role.Button) { onFuel(nearest.station) }.then(modifier),
    onLong = onLong,
    arrow = { (nearest.bearingDeg - screenUpDeg()).toFloat() },
)

/** Next station on the track: distance (+ detour off the track); green/amber/red = what is left of the range there. A tap opens its info. */
@Composable
internal fun FuelOnTrackRow(nav: NavState?, match: TrackMatch?, ahead: FuelAhead?, modifier: Modifier = Modifier, onFuel: (FuelStation) -> Unit, /** Around the area to tap. */ outside: Modifier = Modifier, onLong: ((Boolean) -> Unit)? = null) {
    val fuel = nav?.nextFuel?.takeIf { match != null }
    InfoRow(
        NorthstarIcons.Fuel, "Fuel on track" + (fuel?.item?.name?.let { " · $it" } ?: if (fuel == null && ahead != null) " · none" else ""),
        when {
            // Distance on the track, plus the detour off it; whether the range reaches it shows in the color
            fuel != null -> units.distance(fuel.distanceM, 1)
            ahead != null -> "${if (ahead.marginKm >= 0) "+" else "−"}${units.fromKm(kotlin.math.abs(ahead.marginKm)).roundToInt()} ${units.distanceUnit} at end"
            else -> NO_VALUE
        },
        valueColor = fuelColor(ahead?.level),
        modifier = outside.then(if (fuel != null) Modifier.clickable(role = Role.Button) { onFuel(fuel.item) } else Modifier).then(modifier),
        onLong = onLong,
        extra = fuel?.offsetM?.takeIf { it >= 100 }?.let { "+${units.distance(it, 1)}" },
    )
}

/** Arrival at the end of the followed track, or the time left; a tap changes between them. */
@Composable
internal fun TrackEndRow(nav: NavState?, match: TrackMatch?, tracks: TrackController, timeLeft: Boolean, modifier: Modifier, onTime: () -> Unit) = InfoRow(
    NorthstarIcons.Flag, (if (timeLeft && match != null) "Time left" else "Track end") + (match?.let { " · ${units.distance(it.remainingM, 0)}" } ?: ""),
    match?.let { trackAhead(nav, tracks)?.end(timeLeft) } ?: NO_VALUE,
    modifier = if (match != null) Modifier.rowButton().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = END_LABEL, onClick = onTime).then(modifier).padding(ROW_BUTTON_SIDE) else modifier,
)

/** "Reset": the marked trips at once (marking them was the first step), else the tank after a fill-up, asking once before. */
@Composable
internal fun FuelReset(modifier: Modifier, marks: MutableState<TripMarks>, height: Dp = 56.dp, /** No room for the long answer. */ short: Boolean = false) {
    var confirm by remember { mutableStateOf(false) }
    // The remote's frame: "Reset" makes way for the question and comes back after it, the frame goes along
    val input = LocalInputModeManager.current
    val reset = remember { FocusRequester() }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(confirm) {
        if (asked && input.inputMode == InputMode.Keyboard) runCatching { reset.requestFocus() }
        asked = confirm
    }
    // A trip marked while the tank's question is open: it is about the trip now, and the frame stays on it
    val tank = marks.value.tank
    LaunchedEffect(tank) { if (!tank) { asked = false; confirm = false } }
    if (confirm && tank) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WideButton("Cancel", NorthstarColors.Raised, Color.White, Modifier.weight(1f).focusRequester(reset), height) { confirm = false }
            WideButton(if (short) "Tank full" else "Reset – tank full", NorthstarColors.Trail, NorthstarColors.Night, Modifier.weight(1f), height) { FuelTrip.refuel(); confirm = false }
        }
    } else {
        WideButton(marks.value.label, if (tank) NorthstarColors.Raised else NorthstarColors.Trail, if (tank) Color.White else NorthstarColors.Night, modifier.focusRequester(reset), height) {
            if (tank) { asked = true; confirm = true } else { TripMeters.reset(marks.value.trips); marks.value = TripMarks() }
        }
    }
}

internal fun zoneColor(zone: FuelZone) = when (zone) {
    FuelZone.RED -> NorthstarColors.Danger
    FuelZone.YELLOW -> NorthstarColors.Warn
    FuelZone.GREEN -> NorthstarColors.Trail
}

@Composable
internal fun InfoRow(
    icon: ImageVector, label: String, value: String, valueColor: Color = Color.White, modifier: Modifier = Modifier,
    /** Direction to it, clockwise from the top of the screen (read in the draw phase). */
    arrow: (() -> Float)? = null,
    /** Goes with the value, smaller (detour): beside it, or below it to leave a long label the room. */
    extra: String? = null,
    /** Tells whether the label needs two lines. */
    onLong: ((Boolean) -> Unit)? = null,
) {
    // A label too long for its line (name of a fuel station) gets two smaller ones, hardly higher than the value next to it
    var long by remember(label) { mutableStateOf(false) }
    onLong?.let { tell -> LaunchedEffect(long) { tell(long) } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon, valueColor.takeIf { it != Color.White })
        Text(
            label, color = NorthstarColors.Muted, fontSize = if (long) 13.sp else 16.sp, lineHeight = if (long) 14.sp else TextUnit.Unspecified,
            maxLines = if (long) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 6.dp),
            onTextLayout = { if (!long && it.isLineEllipsized(0)) long = true },
        )
        arrow?.let { DirectionArrow(it, valueColor, Modifier.padding(end = 8.dp).size(18.dp)) }
        val main = @Composable { Text(value, color = valueColor, fontSize = 20.sp, lineHeight = if (long) 20.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold, maxLines = 1) }
        if (long && extra != null) Column(horizontalAlignment = Alignment.End) {
            main()
            Text(extra, color = valueColor, fontSize = 14.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        } else {
            main()
            extra?.let { Text(it, color = valueColor, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 5.dp)) }
        }
    }
}


/** A row that is a button reaches a little beyond its texts: the remote's frame goes around them, not across. */
internal fun Modifier.rowButton(): Modifier = layout { row, room ->
    val side = 6.dp.roundToPx()
    val p = row.measure(room.copy(minWidth = room.maxWidth + 2 * side, maxWidth = room.maxWidth + 2 * side))
    layout(room.maxWidth, p.height) { p.place(-side, 0) }
}
internal val ROW_BUTTON_SIDE = PaddingValues(horizontal = 6.dp)

/** Small symbol in front of a fuel panel row (decorative: the label next to it says the same). */
@Composable
internal fun RowIcon(icon: ImageVector, /** Filled with it: what the row says about the fuel. */ signal: Color? = null) {
    Box(
        Modifier.padding(end = 8.dp).size(24.dp).background(signal ?: NorthstarColors.Inset, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (signal != null) NorthstarColors.OnSignal else NorthstarColors.Muted, modifier = Modifier.size(17.dp)) }
}

@Composable
private fun WideButton(text: String, color: Color, textColor: Color, modifier: Modifier, height: Dp, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.height(height).buttonFace(shape, color, focused).clip(shape).clickable(touch, frameAround(shape), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (focused) FocusInk else textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}


internal fun cardinal(deg: Double): String =
    listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((deg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]
