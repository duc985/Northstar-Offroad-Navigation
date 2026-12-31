package app.northstar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.Ahead
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.NearestFuel
import app.northstar.screen.fuelColor
import app.northstar.core.units
import app.northstar.fuel.FuelTrip
import app.northstar.screen.TrackAhead
import app.northstar.screen.zoneColor

// Parts of the trip box: arrival, time and way still to go, the tank, the next fuel station, "save this place", "End" and the route options.
// On the map it is the card at the right (NavPanel), on the dashboards the one on the small map or a tile (screen/TrackAhead.kt).

/** What the buttons of the trip box do. */
internal class TripActions(val savePlace: () -> Unit, /** Asks first. */ val end: () -> Unit, /** "Road blocked", profile and what to avoid. */ val options: () -> Unit)

/** Arrival on the left, the way still to go on the right; without the arrival "left" says what the figure is. */
@Composable
internal fun ArrivalRow(arrival: String?, remainingM: Double, large: TextUnit = 25.sp, small: TextUnit = 19.sp) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val w = maxWidth
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (arrival != null) FitText(arrival, Color.White, MapNumber.copy(fontSize = large), w * 0.56f)
        else Text("left", color = NorthstarColors.Muted, fontSize = 14.sp, maxLines = 1, softWrap = false)
        FitText(units.longDistance(remainingM), Color.White, MapNumber.copy(fontSize = if (arrival != null) small else large), w * if (arrival != null) 0.4f else 0.7f)
    }
}

/** Unpaved ways still to come, and what the map says nothing about; nothing where there is neither. */
@Composable
internal fun UnpavedLeft(ahead: TrackAhead) {
    val left = ahead.left.takeIf { ahead.progress != null } ?: return
    if (left.unpavedM >= UNPAVED_FROM_M) SurfaceLine(units.longDistance(left.unpavedM) + " unpaved left", SurfaceColors.UNPAVED, SurfaceColors.UNPAVED)
    if (left.muchUnknown) SurfaceLine(units.longDistance(left.unknownM) + " unknown", NorthstarColors.Muted, SurfaceColors.UNKNOWN)
}

/** Less is only the noise of matching the track to the map. */
private const val UNPAVED_FROM_M = 50.0

@Composable
private fun SurfaceLine(text: String, color: Color, swatch: Color) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val room = maxWidth - 14.dp
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 5.dp).size(9.dp).background(swatch, RoundedCornerShape(2.dp)))
        FitText(text, color, TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold), room)
    }
}

/** Riding time left and what is in the tank; both smaller where a narrow box or a large system font leaves too little width. */
@Composable
internal fun TimeAndTank(time: String?) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val room = maxWidth - 8.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        FitText(time.orEmpty(), NorthstarColors.Muted, TextStyle(fontSize = 15.sp), room * 0.42f)
        TankLeft(room * if (time == null) 1f else 0.58f)
    }
}

/** What is in the tank now: a drop filled as far as the tank is, "~" for an estimate. */
@Composable
private fun TankLeft(room: Dp) {
    val trip by FuelTrip.state.collectAsState()
    val g = trip.gauge
    val color = zoneColor(g.zone)
    val text = (if (g.bikeRangeKm == null) "~ " else "") + units.volume(g.leftL, 1)
    Row(Modifier.clearAndSetSemantics { contentDescription = "In the tank: $text" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        TankDrop(g.fraction.toFloat(), color)
        FitText(text, color, TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold), room - 20.dp)
    }
}

@Composable
private fun TankDrop(level: Float, color: Color) = Canvas(Modifier.size(15.dp, 20.dp)) {
    val line = 1.8.dp.toPx()
    val w = size.width; val h = size.height
    val p = Path().apply {
        moveTo(w / 2, h * 0.05f)
        cubicTo(w * 0.62f, h * 0.3f, w * 0.93f, h * 0.46f, w * 0.93f, h * 0.66f)
        cubicTo(w * 0.93f, h * 0.85f, w * 0.74f, h * 0.95f, w / 2, h * 0.95f)
        cubicTo(w * 0.26f, h * 0.95f, w * 0.07f, h * 0.85f, w * 0.07f, h * 0.66f)
        cubicTo(w * 0.07f, h * 0.46f, w * 0.38f, h * 0.3f, w / 2, h * 0.05f)
        close()
    }
    clipPath(p) { drawRect(color, Offset(0f, h * (1 - level.coerceIn(0f, 1f))), Size(w, h)) }
    drawPath(p, color, style = Stroke(line, join = StrokeJoin.Round))
}

/** A fuel station: the pump on its color, as on the dashboard. The tank is never shown with it, that is the drop. */
@Composable
internal fun StationSign(color: Color) = Box(Modifier.size(24.dp).background(color, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
    Icon(NorthstarIcons.Fuel, null, Modifier.size(17.dp), tint = NorthstarColors.OnSignal)
}

/** The next station on the track without words: its sign, the distance and the detour. A tap opens it; large enough for gloves. */
@Composable
internal fun StationRow(fuel: Ahead<FuelStation>, color: Color, onClick: (() -> Unit)?) {
    val text = units.longDistance(fuel.distanceM) + if (fuel.offsetM >= 100) " +${units.longDistance(fuel.offsetM)}" else ""
    StationLine(text, "Fuel on track" + fuel.item.name?.let { ", $it" }.orEmpty() + ", $text", color, onClick)
}

/** The nearest station all around in the same place: straight distance, and an arrow because it is not on the track. */
@Composable
internal fun NearbyStationRow(fuel: NearestFuel, screenUpDeg: () -> Float, onClick: (() -> Unit)?) {
    val trip by FuelTrip.state.collectAsState()
    val text = units.shortDistance(fuel.distanceM)
    StationLine(text, "Fuel nearby" + fuel.station.name?.let { ", $it" }.orEmpty() + ", $text", fuelColor(fuel.level(trip.gauge.rangeKm)), onClick) {
        (fuel.bearingDeg - screenUpDeg()).toFloat()
    }
}

@Composable
private fun StationLine(text: String, spoken: String, color: Color, onClick: (() -> Unit)?, arrow: (() -> Float)? = null) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val room = maxWidth - 24.dp - 8.dp - if (arrow != null) 28.dp else 0.dp
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open fuel station", onClick = onClick) else Modifier)
            .heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        StationSign(if (color == Color.White) NorthstarColors.Trail else color)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (arrow != null) DirectionArrow(arrow, color, Modifier.size(20.dp))
            FitText(text, color, TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold), room)
        }
    }
}

/** On the way to a fuel station: the ways back to the track left for it. */
@Composable
internal fun WaysBackKey(onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
    TripKey("Back to track", 48.dp, Modifier.weight(1f), onClick) { focused ->
        Text("Back to track", color = if (focused) FocusInk else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

/** "Save this place", "End" and the three dots for the route options. */
@Composable
internal fun TripKeys(actions: TripActions, modifier: Modifier = Modifier, height: Dp = 48.dp, pin: Modifier = Modifier) = Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    TripKey("Save this place", height, pin.weight(1f), actions.savePlace) { focused ->
        val ink = if (focused) FocusInk else accentColors.ink
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(NorthstarIcons.Pin, null, Modifier.size(26.dp), tint = ink)
            Icon(NorthstarIcons.Add, null, Modifier.size(16.dp), tint = ink)
        }
    }
    TripKey("End", height, Modifier.weight(1f), actions.end) { focused ->
        Text("End", color = if (focused) FocusInk else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
    TripKey("Route options", height, Modifier.weight(1f), actions.options) { focused ->
        Icon(NorthstarIcons.More, null, Modifier.size(30.dp), tint = if (focused) FocusInk else accentColors.ink)
    }
}

@Composable
private fun TripKey(label: String, height: Dp, modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.(focused: Boolean) -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.height(height).buttonFace(shape, NorthstarColors.Raised, focused, line = null).clip(shape)
            .clickable(touch, frameAround(shape), role = Role.Button, onClickLabel = label, onClick = onClick).clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content(focused) }
}
