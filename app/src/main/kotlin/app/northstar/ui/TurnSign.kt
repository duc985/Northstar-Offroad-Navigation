package app.northstar.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import app.northstar.core.route.Maneuver
import kotlin.math.cos
import kotlin.math.sin

/** Dark arrow on a yellow field: always yellow, a turn has no severity as a curve has. */
@Composable
internal fun TurnSign(m: Maneuver, size: Dp) =
    ManeuverIcon(m, NorthstarColors.OnSignal, Modifier.size(size).background(NorthstarColors.Attention, RoundedCornerShape(percent = 20)).padding(size * 0.05f))

fun maneuverLabel(m: Maneuver) = when (m) {
    Maneuver.CONTINUE -> "straight on"
    Maneuver.SLIGHT_LEFT -> "slight left"; Maneuver.LEFT -> "left"; Maneuver.SHARP_LEFT -> "sharp left"
    Maneuver.SLIGHT_RIGHT -> "slight right"; Maneuver.RIGHT -> "right"; Maneuver.SHARP_RIGHT -> "sharp right"
    Maneuver.KEEP_LEFT -> "keep left"; Maneuver.KEEP_RIGHT -> "keep right"
    Maneuver.UTURN -> "turn around"; Maneuver.ROUNDABOUT -> "roundabout"; Maneuver.ARRIVE -> "destination"
}

/** Arrow for a maneuver: stem from below, then the new direction with an arrow head. */
@Composable
fun ManeuverIcon(m: Maneuver, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.minDimension
        val stroke = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cx = size.width / 2
        val bottom = Offset(cx, size.height * 0.92f)
        when (m) {
            Maneuver.ARRIVE -> {
                // Destination pin: ring with a dot
                drawCircle(color, radius = w * 0.28f, center = Offset(cx, size.height * 0.42f), style = stroke)
                drawCircle(color, radius = w * 0.1f, center = Offset(cx, size.height * 0.42f))
                drawLine(color, Offset(cx, size.height * 0.7f), bottom, strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            Maneuver.UTURN -> {
                val r = w * 0.2f
                val right = cx + r; val left = cx - r; val top = size.height * 0.3f
                val path = Path().apply {
                    moveTo(right, bottom.y); lineTo(right, top)
                    arcTo(androidx.compose.ui.geometry.Rect(left, top - r, right, top + r), 0f, -180f, false)
                    lineTo(left, size.height * 0.62f)
                }
                drawPath(path, color, style = stroke)
                arrowHead(Offset(left, size.height * 0.7f), Math.PI / 2, w, color)
            }
            Maneuver.ROUNDABOUT -> {
                val c = Offset(cx, size.height * 0.48f); val r = w * 0.18f
                drawCircle(color, radius = r, center = c, style = stroke)
                drawLine(color, bottom, Offset(cx, c.y + r), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(cx, c.y - r), Offset(cx, size.height * 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                arrowHead(Offset(cx, size.height * 0.1f), -Math.PI / 2, w, color)
            }
            else -> {
                val a = Math.toRadians(m.angleDeg ?: 0.0)
                // The way in from below, then the new direction (0 = up, positive = to the right); all of it in the middle of the field
                val dx = sin(a).toFloat(); val dy = -cos(a).toFloat()
                val stem = 0.38f; val leg = 0.33f; val tip = leg + 0.2f
                val left = minOf(0f, dx * tip); val right = maxOf(0f, dx * tip); val top = minOf(0f, dy * tip); val low = maxOf(stem, dy * tip)
                val mid = Offset(center.x - (left + right) / 2 * w, center.y - (top + low) / 2 * w)
                val end = Offset(mid.x + dx * leg * w, mid.y + dy * leg * w)
                drawPath(Path().apply { moveTo(mid.x, mid.y + stem * w); lineTo(mid.x, mid.y); lineTo(end.x, end.y) }, color, style = stroke)
                arrowHead(end, kotlin.math.atan2(dy.toDouble(), dx.toDouble()), w, color)
            }
        }
    }
}

/** Filled arrow head at [tip] pointing in screen direction [a] (radians, atan2 of dy/dx). */
private fun DrawScope.arrowHead(tip: Offset, a: Double, w: Float, color: Color) {
    val s = w * 0.2f
    val p = Path().apply {
        moveTo(tip.x + (s * cos(a)).toFloat(), tip.y + (s * sin(a)).toFloat())
        lineTo(tip.x + (s * cos(a + 2.4)).toFloat(), tip.y + (s * sin(a + 2.4)).toFloat())
        lineTo(tip.x + (s * cos(a - 2.4)).toFloat(), tip.y + (s * sin(a - 2.4)).toFloat())
        close()
    }
    drawPath(p, color)
}
