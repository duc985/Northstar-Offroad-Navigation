package app.northstar.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.FuelSegment
import app.northstar.ui.MapNumber
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons

/** Coolant scale from C to H (°C): below [COOL_C] still cold (blue), over [HOT_C] too hot (red). */
private const val SCALE_FROM_C = 40.0
private const val SCALE_TO_C = 120.0
private const val COOL_C = 60.0
internal const val HOT_C = 105.0
/** Blue of the cold/normal range on the dashboard scales (coolant cold, rpm normal range) – the same in every accent. */
internal val GAUGE_BLUE = Color(0xFF4A9BFF)

/** Where a coolant temperature sits on the scale, 0 (C) … 1 (H). */
internal fun coolantShare(c: Double): Float = ((c - SCALE_FROM_C) / (SCALE_TO_C - SCALE_FROM_C)).toFloat().coerceIn(0f, 1f)

/**
 * Coolant temperature as a colored scale: thermometer, value, bar from C to H (blue while cold, amber when warm, red
 * when too hot) with a white marker; filled bright up to the value, dim beyond. Without data the bar stays dim.
 */
@Composable
internal fun CoolantScale(coolantC: Double?, value: String?, hot: Boolean, alpha: Float, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(NorthstarIcons.Thermometer, "Coolant", tint = if (hot) NorthstarColors.Danger.copy(alpha = alpha) else Color.White, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(
                value ?: "–", color = (if (hot) NorthstarColors.Danger else if (value == null) NorthstarColors.Muted else Color.White).copy(alpha = alpha),
                fontSize = 24.sp, style = MapNumber, maxLines = 1, modifier = Modifier.align(Alignment.End),
            )
            val stops = arrayOf(
                0f to GAUGE_BLUE, coolantShare(COOL_C) to GAUGE_BLUE, coolantShare(COOL_C + 15) to NorthstarColors.Warn,
                coolantShare(HOT_C - 5) to NorthstarColors.Warn, coolantShare(HOT_C) to NorthstarColors.Danger, 1f to NorthstarColors.Danger,
            )
            ScaleBar(coolantC?.let { coolantShare(it) }, stops, Modifier.fillMaxWidth().height(10.dp))
            EndLabels("C", "H")
        }
    }
}

/**
 * Fuel as a scale: pump, the 50-km segments of the tank (colored by how much range is left, core `FuelGauge`), a white
 * marker at the fill level and E / F under it.
 */
@Composable
internal fun FuelScale(segments: List<FuelSegment>, fillShare: Float, modifier: Modifier, barHeight: Dp = 22.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(NorthstarIcons.Fuel, "Fuel", tint = Color.White, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            TankBar(segments, fillShare, Modifier.fillMaxWidth().height(barHeight))
            EndLabels("E", "F")
        }
    }
}

@Composable
private fun EndLabels(start: String, end: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(start, color = NorthstarColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text(end, color = NorthstarColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Gradient bar: bright up to [share] (null = no data: all dim), dim beyond, a white marker at [share]. */
@Composable
private fun ScaleBar(share: Float?, stops: Array<Pair<Float, Color>>, modifier: Modifier) {
    Canvas(modifier) {
        val r = CornerRadius(size.height / 2)
        val dim = Brush.horizontalGradient(*stops.map { it.first to it.second.copy(alpha = 0.22f) }.toTypedArray())
        drawRoundRect(dim, cornerRadius = r)
        if (share == null) return@Canvas
        val x = share * size.width
        if (x > 0f) drawRoundRect(Brush.horizontalGradient(*stops, endX = size.width), size = Size(x, size.height), cornerRadius = r)
        val mw = 3.dp.toPx()
        drawRect(Color.White, Offset((x - mw / 2).coerceIn(0f, size.width - mw), -2.dp.toPx()), Size(mw, size.height + 4.dp.toPx()))
    }
}

/** Tank: range left in segments of 50 km (zone colors), a white marker at the fill level. */
@Composable
private fun TankBar(segments: List<FuelSegment>, fillShare: Float, modifier: Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(50))) {
        drawRect(NorthstarColors.Raised)
        val max = segments.lastOrNull()?.toKm ?: return@Canvas
        fun x(km: Double) = (km / max).toFloat() * size.width
        for (seg in segments) {
            val from = x(seg.fromKm)
            // Dim tint of the zone beyond the fill level, so the scale reads at a glance
            drawRect(zoneColor(seg.zone).copy(alpha = 0.18f), Offset(from, 0f), Size(x(seg.toKm) - from, size.height))
            if (seg.filled > 0) drawRect(zoneColor(seg.zone), Offset(from, 0f), Size((x(seg.toKm) - from) * seg.filled.toFloat(), size.height))
            if (seg.fromKm > 0) drawRect(NorthstarColors.Night, Offset(from - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        }
        val mw = 3.dp.toPx()
        drawRect(Color.White, Offset((fillShare * size.width - mw / 2).coerceIn(0f, size.width - mw), 0f), Size(mw, size.height))
    }
}
