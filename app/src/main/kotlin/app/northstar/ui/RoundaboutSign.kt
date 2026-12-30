package app.northstar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import app.northstar.core.angleDiff
import app.northstar.core.nav.RoundaboutPass
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

fun roundaboutLabel(exit: Int?) = exit?.let { "exit $it" } ?: "roundabout"

/**
 * The roundabout as it is on the map, turned so that the rider comes from below: its other exits grey, the way through it with
 * an arrow, the exit's number in the middle.
 */
@Composable
fun RoundaboutSymbol(pass: RoundaboutPass, exit: Int?, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val w = size.minDimension
        val c = center
        val r = w * 0.235f; val line = w * 0.095f
        val roads = Color(0xFF6F8A94); val way = NorthstarColors.Attention
        // Direction on screen: 0 = up, clockwise; the way in lies at 180
        fun turned(bearing: Double) = bearing - pass.enterDeg + 180
        fun at(deg: Double, radius: Float) = Offset(c.x + radius * sin(Math.toRadians(deg)).toFloat(), c.y - radius * cos(Math.toRadians(deg)).toFloat())
        val sign = if (pass.roundabout.clockwise) 1 else -1
        // From the way in to the way out along the ring; hardly any or nearly all the way round: keep both apart
        var sweep = (turned(pass.leaveDeg) - 180) * sign
        sweep = ((sweep % 360) + 360) % 360
        if (sweep < 40 && exit != null && exit > 1) sweep += 360
        sweep = sweep.coerceIn(40.0, 320.0)
        val out = 180 + sweep * sign
        // The other exits, both carriageways of a road as one. Not a road that only leads in: it would look like an exit left out of the count
        val others = ArrayList<Double>()
        for (a in pass.roundabout.arms) {
            val d = turned(a.bearingDeg)
            if (!a.counts || !a.leave || abs(angleDiff(d, 180.0)) < 28 || abs(angleDiff(d, out)) < 28 || others.any { abs(angleDiff(it, d)) < 28 }) continue
            others += d
        }
        for (d in others) drawLine(roads, at(d, r), at(d, w * 0.44f), line, StrokeCap.Round)
        drawCircle(roads, r, c, style = Stroke(line))
        // The way in one piece, on a dark edge that lifts it off the ring
        val start = at(180.0, w * 0.47f); val leg = at(out, w * 0.37f)
        val route = Path().apply {
            moveTo(start.x, start.y)
            arcTo(Rect(c, r), 90f, (sweep * sign).toFloat(), false)
            lineTo(leg.x, leg.y)
        }
        val head = head(at(out, w * 0.5f), out, w * 0.155f)
        val edge = Color(0xFF0C1C23)
        drawPath(route, edge, style = Stroke(line * 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(head, edge, style = Stroke(line * 0.5f, join = StrokeJoin.Round))
        drawPath(route, way, style = Stroke(line * 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(head, way)
        exit?.let {
            val t = measurer.measure("$it", MapNumber.copy(fontSize = (w * 0.28f / fontScale / density).sp, color = Color.White))
            drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f))
        }
    }
}

/** Arrow head with its [tip] pointing to [deg] (0 = up, clockwise). */
private fun head(tip: Offset, deg: Double, s: Float): Path {
    val a = Math.toRadians(deg)
    fun p(along: Float, side: Float) = Offset(tip.x + (along * sin(a) + side * cos(a)).toFloat(), tip.y + (-along * cos(a) + side * sin(a)).toFloat())
    val l = p(-s, -s * 0.85f); val r = p(-s, s * 0.85f)
    return Path().apply { moveTo(tip.x, tip.y); lineTo(l.x, l.y); lineTo(r.x, r.y); close() }
}
