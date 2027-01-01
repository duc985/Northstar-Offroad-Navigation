package app.northstar.ui

import app.northstar.core.units
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.module.DeviceLink
import app.northstar.module.StatusChip

/**
 * The status line in three parts – the system status bar is hidden in full screen. Left: phone battery, clock, module
 * markers (e.g. a red "● REC") and sunset; middle: GPS and altitude; right: the Bluetooth devices ([devices]: OBD2,
 * remote, LoRa – each with the Bluetooth symbol, blue when connected, gray when not). With [chipsOnly] (status line
 * switched off) only the module markers are shown, centered.
 */
@Composable
fun StatusLine(
    nowMs: Long, battery: Int?, charging: Boolean, altitudeM: Double?, modifier: Modifier = Modifier,
    chips: List<StatusChip> = emptyList(), chipsOnly: Boolean = false,
    /** GPS fix and accuracy; null = not shown (setting off). */
    gps: GpsQuality? = null,
    fontSize: TextUnit = 12.sp,
    /** Sunset and daylight left (text, true = less than an hour: amber); null = not shown. */
    daylight: Pair<String, Boolean>? = null,
    devices: List<DeviceLink> = emptyList(),
) {
    val sep = " · "
    fun AnnotatedString.Builder.next() { if (length > 0) append(sep) }
    fun chipText(short: Boolean) = buildAnnotatedString {
        for (c in chips) { next(); withStyle(SpanStyle(color = c.color)) { append(if (short) c.shortText else c.text) } }
    }
    if (chipsOnly) {
        Box(modifier, contentAlignment = Alignment.Center) { LineText(chipText(short = false), fontSize, Color.White) }
        return
    }
    val low = battery != null && battery <= 15 && !charging
    fun leftText(withChips: Boolean, symbol: Boolean = true, level: Boolean = true, daylight: Pair<String, Boolean>? = null) = buildAnnotatedString {
        battery?.takeIf { level }?.let {
            withStyle(SpanStyle(color = if (low) NorthstarColors.Danger else Color.White)) { append("${if (!symbol) "" else if (charging) "⚡ " else "🔋 "}$it %") }
        }
        next(); append(units.clock(nowMs))
        if (withChips && chips.isNotEmpty()) { next(); append(chipText(short = false)) }
        daylight?.let { (text, soon) ->
            next()
            if (soon) withStyle(SpanStyle(color = NorthstarColors.Warn)) { append(text) } else append(text)
        }
    }
    // From all of it to the clock: the first one that has room is shown. A time that is cut off would be worth nothing
    fun leftTexts(withChips: Boolean): List<AnnotatedString> {
        val sun = daylight?.let { it.first.substringBefore(sep) to it.second } // without the time left
        return listOfNotNull(
            leftText(withChips, daylight = daylight), leftText(withChips, daylight = sun), leftText(withChips, symbol = false, daylight = sun),
            leftText(withChips, level = false, daylight = sun).takeIf { !low }, leftText(withChips), leftText(withChips, level = false).takeIf { !low },
        )
    }
    BoxWithConstraints(modifier) {
        // Narrow (phone upright): no altitude, the devices take the room they need and the left part is shortened. The
        // module markers come first, in their short form: they say whether the ride is recorded and must never be cut off
        val narrow = maxWidth < NARROW
        val middle = buildAnnotatedString {
            gps?.let { withStyle(SpanStyle(color = it.color)) { append(it.text) } }
            if (!narrow) altitudeM?.let { next(); append("⛰ ${units.heightText(it)}") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (narrow && chips.isNotEmpty()) LineText(chipText(short = true), fontSize, Color.White, Modifier.padding(end = 8.dp))
            // Wide: equal room left and right, so the middle stays centered
            BoxWithConstraints(Modifier.weight(1f)) {
                val measurer = rememberTextMeasurer()
                val style = LocalTextStyle.current.merge(TextStyle(fontSize = fontSize, fontWeight = FontWeight.Bold))
                val texts = leftTexts(withChips = !narrow)
                LineText(texts.firstOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth } ?: texts.last(), fontSize, Color.White)
            }
            if (middle.isNotEmpty()) LineText(middle, fontSize, Color.White, Modifier.padding(horizontal = if (narrow) 8.dp else 12.dp))
            Row(if (narrow) Modifier else Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                for (d in devices) {
                    val color = if (d.connected) BLUETOOTH_BLUE else NorthstarColors.Muted
                    Text(d.name, color = color, fontSize = fontSize, lineHeight = fontSize * 1.2f, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = if (narrow) 6.dp else 10.dp))
                    Icon(
                        NorthstarIcons.Bluetooth, if (d.connected) "${d.name} connected" else "${d.name} not connected",
                        tint = color, modifier = Modifier.size(with(LocalDensity.current) { (fontSize * 1.2f).toDp() }),
                    )
                }
            }
        }
    }
}

/** Below this width the status line is laid out for a phone held upright. */
private val NARROW = 600.dp

/** Blue of a connected Bluetooth device in the status line. */
private val BLUETOOTH_BLUE = Color(0xFF4A9BFF)

@Composable
private fun LineText(text: AnnotatedString, fontSize: TextUnit, color: Color, modifier: Modifier = Modifier) {
    Text(text, fontSize = fontSize, lineHeight = fontSize * 1.2f, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = color, modifier = modifier)
}

/** GPS state for the status line: no fix, or the fix with its accuracy (green ≤ 10 m, amber ≤ 25 m, red above). */
data class GpsQuality(val fix: Boolean, val accuracyM: Double?) {
    val text: String get() = when {
        !fix -> "GPS no fix"
        accuracyM == null -> "GPS fix"
        else -> "GPS ±${units.heightText(accuracyM)}"
    }
    val color: Color get() = when {
        !fix -> NorthstarColors.Danger
        accuracyM == null || accuracyM <= 10 -> NorthstarColors.Trail
        accuracyM <= 25 -> NorthstarColors.Warn
        else -> NorthstarColors.Danger
    }
}

/** Battery level (%) and charging state from the sticky system broadcast. */
fun batteryState(context: Context): Pair<Int?, Boolean> {
    val i: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null to false
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else null
    return pct to (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
}
