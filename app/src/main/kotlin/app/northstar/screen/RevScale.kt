package app.northstar.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.obd.ObdLink
import app.northstar.ui.MapNumber
import app.northstar.ui.NorthstarColors
import kotlin.math.roundToInt

/** Share of [maxRpm] where the upper (amber) range starts, and where the red range starts. */
private const val UPPER_FROM = 0.6f
private const val RED_FROM = 0.8f

/**
 * Rev scale at the bottom of the dashboard: the rpm as a big number, a wedge of segments up to [maxRpm] in three ranges
 * (blue, amber from 60 %, red from 80 %, a white line where red starts) and the thousands under it, red in the
 * red range. Unlit segments keep a dim tint of their range, so the scale reads also without data. "OBD2" at the end is
 * green when the adapter is connected (amber while searching); a tap on it opens the adapter choice.
 */
@Composable
internal fun RevBar(rpm: Int?, maxRpm: Int, link: ObdLink, onObd: () -> Unit, modifier: Modifier) {
    val live = rpm?.takeIf { link == ObdLink.CONNECTED }
    val measurer = rememberTextMeasurer()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(78.dp), horizontalAlignment = Alignment.End) {
            Text(live?.toString() ?: "–", color = if (live == null) NorthstarColors.Muted else Color.White, fontSize = 26.sp, style = MapNumber, maxLines = 1)
            Text("r/min", color = NorthstarColors.Muted, fontSize = 11.sp, maxLines = 1)
        }
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val max = maxRpm.coerceAtLeast(1000)
            val labelH = 17.dp.toPx()
            val barH = size.height - labelH - 2.dp.toPx()
            val n = 40
            val gap = 3.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            val lit = live?.let { (it.toFloat() / max * n).roundToInt().coerceIn(0, n) } ?: 0
            for (i in 0 until n) {
                val share = i.toFloat() / n
                val range = when { share >= RED_FROM -> NorthstarColors.Danger; share >= UPPER_FROM -> NorthstarColors.Warn; else -> GAUGE_BLUE }
                val c = if (i < lit) range else range.copy(alpha = 0.16f)
                // Height rises with the rpm: 35 % at the left, full height at the right, bottom-aligned
                val h = barH * (0.35f + 0.65f * i / (n - 1))
                drawRoundRect(c, Offset(i * (w + gap), barH - h), Size(w, h), CornerRadius(2.dp.toPx()))
            }
            // Where red starts
            val redX = size.width * RED_FROM - gap / 2
            drawRect(Color.White, Offset(redX - 1.dp.toPx(), 0f), Size(2.dp.toPx(), barH))
            // Thousands under the scale (every second one when there are many)
            val thousands = max / 1000
            val step = if (thousands > 12) 2 else 1
            for (k in step..thousands step step) {
                val x = size.width * (k * 1000f / max)
                val red = k * 1000f >= max * RED_FROM
                val text = measurer.measure(
                    k.toString(),
                    TextStyle(color = if (red) NorthstarColors.Danger else NorthstarColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                )
                val tx = (x - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
                drawText(text, topLeft = Offset(tx, size.height - text.size.height))
            }
        }
        val obdColor = when (link) { ObdLink.CONNECTED -> Color(0xFF43A047); ObdLink.SEARCHING -> Color(0xFFFFB300); ObdLink.OFF -> NorthstarColors.Muted }
        Column(
            Modifier.width(64.dp).fillMaxHeight().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Choose OBD2 adapter", onClick = onObd),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text("OBD2", color = obdColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
