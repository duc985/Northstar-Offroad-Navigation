package app.northstar.ui

import app.northstar.core.units
import app.northstar.core.nav.CurveDetector
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.route.Maneuver
import app.northstar.core.route.StepAhead
import kotlin.math.cos
import kotlin.math.sin

/** Next turn of the route: big arrow, distance, the road taken there (no sound – Northstar is read, not heard). */
@Composable
fun TurnCard(next: StepAhead, modifier: Modifier = Modifier) {
    val s = next.step
    val text = when (s.maneuver) {
        Maneuver.ARRIVE -> "destination"
        Maneuver.ROUNDABOUT -> listOfNotNull(s.exit?.let { "exit $it" } ?: "roundabout", s.street).joinToString(" · ")
        else -> s.street ?: maneuverLabel(s.maneuver)
    }
    Column(modifier.mapCard().padding(8.dp)) {
        SignRow(curveDistance(next.distanceM)) { TurnSign(s.maneuver, it) }
        Text(text, color = NorthstarColors.Muted, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        val after = next.after; val m = next.afterM
        if (after != null && m != null && m <= CurveDetector.SOON_M) ThenRow(units.shortDistance(m), Modifier.padding(top = 6.dp)) { TurnSign(after.maneuver, it) }
    }
}

/** Dark arrow on a yellow field: always yellow, a turn has no severity as a curve has. */
@Composable
private fun TurnSign(m: Maneuver, size: Dp) =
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
                val mid = Offset(cx, size.height * 0.55f)
                val len = w * 0.36f
                // Direction on screen: 0 = up, positive = to the right
                val end = Offset(mid.x + (len * sin(a)).toFloat(), mid.y - (len * cos(a)).toFloat())
                val path = Path().apply { moveTo(bottom.x, bottom.y); lineTo(mid.x, mid.y); lineTo(end.x, end.y) }
                drawPath(path, color, style = stroke)
                arrowHead(end, kotlin.math.atan2((end.y - mid.y).toDouble(), (end.x - mid.x).toDouble()), w, color)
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
