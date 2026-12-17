package app.northstar.ui

import app.northstar.core.units
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.northstar.module.StatusChip
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Always 24 hours, like the clock on the dashboard. */
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

/**
 * Clock, battery and GPS altitude – the system status bar is hidden in full screen. Markers of modules
 * (e.g. a red "● REC") come first; with [chipsOnly] (status line switched off) only they are shown.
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
) {
    val sep = " · "
    val time = CLOCK.format(Instant.ofEpochMilli(nowMs))
    val parts = if (chipsOnly) emptyList() else buildList {
        add(time)
        battery?.let { add("${if (charging) "⚡" else "🔋"} $it %") }
        altitudeM?.let { add("⛰ ${units.heightText(it)}") }
    }
    val text = buildAnnotatedString {
        for (c in chips) {
            if (length > 0) append(sep)
            withStyle(SpanStyle(color = c.color)) { append(c.text) }
        }
        if (!chipsOnly && gps != null) {
            if (length > 0) append(sep)
            withStyle(SpanStyle(color = gps.color)) { append(gps.text) }
        }
        for (p in parts) {
            if (length > 0) append(sep)
            append(p)
        }
        if (!chipsOnly && daylight != null) {
            if (length > 0) append(sep)
            if (daylight.second) withStyle(SpanStyle(color = NorthstarColors.Warn)) { append(daylight.first) } else append(daylight.first)
        }
    }
    Text(
        text,
        fontSize = fontSize, lineHeight = fontSize * 1.2f, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (battery != null && battery <= 15 && !charging && !chipsOnly) NorthstarColors.Danger else Color.White,
        modifier = modifier,
    )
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
