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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.FuelSegment
import app.northstar.ui.MapNumber
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons

/** Blue of the cold/normal range on the dashboard scales (coolant cold, rpm normal range) – the same in every accent. */
internal val GAUGE_BLUE = Color(0xFF4A9BFF)

/**
 * Fuel as a scale: pump, the 50-km segments of the tank (core `FuelGauge`), a white
 * marker at the fill level and E / F under it.
 */
@Composable
internal fun FuelScale(segments: List<FuelSegment>, fillShare: Float, /** What the range means now: all that is in the tank has this color, so red and yellow show only when they are true. */ color: Color, modifier: Modifier, barHeight: Dp = 22.dp, /** Between E and F. */ middle: String? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(NorthstarIcons.Fuel, "Fuel", tint = Color.White, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            TankBar(segments, fillShare, color, Modifier.fillMaxWidth().height(barHeight))
            EndLabels("E", "F", middle)
        }
    }
}

@Composable
private fun EndLabels(start: String, end: String, middle: String?) {
    Row(Modifier.fillMaxWidth()) {
        Text(start, color = NorthstarColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (middle != null) { Text(middle, color = Color.White, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false); Spacer(Modifier.weight(1f)) }
        Text(end, color = NorthstarColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Tank: range left in segments of 50 km, a white marker at the fill level. */
@Composable
private fun TankBar(segments: List<FuelSegment>, fillShare: Float, color: Color, modifier: Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(50))) {
        drawRect(NorthstarColors.Inset)
        val max = segments.lastOrNull()?.toKm ?: return@Canvas
        fun x(km: Double) = (km / max).toFloat() * size.width
        for (seg in segments) {
            val from = x(seg.fromKm)
            // Beyond the fill level only a dim ground
            drawRect(NorthstarColors.Muted.copy(alpha = 0.10f), Offset(from, 0f), Size(x(seg.toKm) - from, size.height))
            if (seg.filled > 0) drawRect(color, Offset(from, 0f), Size((x(seg.toKm) - from) * seg.filled.toFloat(), size.height))
            if (seg.fromKm > 0) drawRect(NorthstarColors.Night, Offset(from - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        }
        val mw = 3.dp.toPx()
        drawRect(Color.White, Offset((fillShare * size.width - mw / 2).coerceIn(0f, size.width - mw), 0f), Size(mw, size.height))
    }
}
