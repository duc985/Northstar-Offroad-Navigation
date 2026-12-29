package app.northstar.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import app.northstar.core.units
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.Curve
import app.northstar.core.nav.CurveAhead
import app.northstar.core.nav.CurveDetector
import app.northstar.core.nav.CurveSeverity
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Next curve from the track geometry (like DMD2's "Next Curve Geometry"): shape, severity, distance. */
@Composable
fun CurveCard(next: CurveAhead, then: CurveAhead?, modifier: Modifier = Modifier) {
    val c = next.curve
    val color = severityColor(c.severity)
    Column(modifier.mapCard().padding(8.dp)) {
        SignRow(curveDistance(next.distanceM)) { CurveSign(c, Modifier.size(it)) }
        Text(curveLabel(c), fontSize = 14.sp, lineHeight = 18.sp, color = color, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        if (then != null) ThenRow(units.shortDistance(then.distanceM), Modifier.padding(top = 6.dp)) { CurveSign(then.curve, Modifier.size(it)) }
    }
}

/** The curve in dark on a field in the color of its severity: green, yellow or red, seen from the corner of the eye. */
@Composable
fun CurveSign(c: Curve, modifier: Modifier) =
    CurveShape(c, NorthstarColors.OnSignal, modifier.background(severityColor(c.severity), RoundedCornerShape(percent = 20)))

/** The sign of the next curve or turn with its distance, on the cards on the map. */
@Composable
internal fun SignRow(distance: String, sign: @Composable (Dp) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val size = if (maxWidth < 150.dp) 54.dp else 64.dp
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sign(size)
        FitText(distance, Color.White, MapNumber.copy(fontSize = 28.sp), this@BoxWithConstraints.maxWidth - size - 8.dp)
    }
}

/** What follows right after the next curve or turn: "then", its small sign and how far behind the next one it comes. */
@Composable
internal fun ThenRow(distance: String, modifier: Modifier = Modifier, sign: @Composable (Dp) -> Unit) = Column(modifier) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.16f)))
    Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("then", color = NorthstarColors.Muted, fontSize = 14.sp, maxLines = 1)
        sign(26.dp)
        Text(distance, color = Color.White, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

fun severityColor(s: CurveSeverity): Color = when (s) {
    CurveSeverity.EASY -> NorthstarColors.Trail
    CurveSeverity.MEDIUM -> NorthstarColors.Warn
    CurveSeverity.HARD -> NorthstarColors.Danger
}

fun curveLabel(c: Curve): String = "${c.severity.name.lowercase()} ${if (c.isLeft) "left" else "right"} ${abs(c.angleDeg).roundToInt()}°"

/** The curve's shape: straight lead-in upwards, the turn, lead-out with an arrow head. */
@Composable
fun CurveShape(c: Curve, color: Color, modifier: Modifier) {
        Canvas(modifier) {
            // Build the curve: straight lead-in upwards, the curve's turn steps, straight lead-out
            val steps = List(4) { 0.0 } + c.shape + List(4) { 0.0 }
            val pts = ArrayList<Offset>()
            var x = 0.0; var y = 0.0; var h = 0.0
            pts += Offset(0f, 0f)
            for (t in steps) {
                h += Math.toRadians(t)
                x += sin(h) * CurveDetector.STEP_M; y -= cos(h) * CurveDetector.STEP_M
                pts += Offset(x.toFloat(), y.toFloat())
            }
            val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
            val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
            // Everything grows and shrinks with the symbol, or a small one loses its shape
            val thin = size.minDimension / 60.dp.toPx()
            val pad = 10.dp.toPx() * thin
            val scale = (size.minDimension - 2 * pad) / max(maxX - minX, maxY - minY).coerceAtLeast(1f)
            val ox = (size.width - (maxX - minX) * scale) / 2 - minX * scale
            val oy = (size.height - (maxY - minY) * scale) / 2 - minY * scale
            val path = Path().apply {
                pts.forEachIndexed { i, p -> if (i == 0) moveTo(ox + p.x * scale, oy + p.y * scale) else lineTo(ox + p.x * scale, oy + p.y * scale) }
            }
            drawPath(path, color, style = Stroke(width = 7.dp.toPx() * thin, cap = StrokeCap.Round, join = StrokeJoin.Round))
            // Arrow head at the end
            val end = pts.last(); val prev = pts[pts.size - 2]
            val a = kotlin.math.atan2((end.y - prev.y).toDouble(), (end.x - prev.x).toDouble())
            val tip = Offset(ox + end.x * scale, oy + end.y * scale)
            val s = 9.dp.toPx() * thin
            val head = Path().apply {
                moveTo(tip.x + (s * cos(a)).toFloat(), tip.y + (s * sin(a)).toFloat())
                lineTo(tip.x + (s * cos(a + 2.4)).toFloat(), tip.y + (s * sin(a + 2.4)).toFloat())
                lineTo(tip.x + (s * cos(a - 2.4)).toFloat(), tip.y + (s * sin(a - 2.4)).toFloat())
                close()
            }
            drawPath(head, color)
        }
}

fun curveDistance(m: Double) = when {
    m < 20 -> "now"
    m < units.shortLimitM -> units.shortDistance(m)
    else -> units.distance(m, 1)
}
