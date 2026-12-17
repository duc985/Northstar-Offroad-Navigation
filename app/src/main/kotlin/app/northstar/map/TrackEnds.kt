package app.northstar.map

import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.GraphicFactory
import org.mapsforge.core.graphics.Style
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Symbols for the two ends of a track: start = green disc with a white "play" triangle, finish = white disc
 * with a checkered flag pattern. Paints and path are reused every frame.
 */
internal class TrackEnds(gf: GraphicFactory, density: Float) {

    private val r = 11f * density
    /** Outer size including the border. */
    val diameter = 2 * r + 2 * density

    private val green = gf.createPaint().apply { setColor(START); setStyle(Style.FILL) }
    private val white = gf.createPaint().apply { setColor(WHITE); setStyle(Style.FILL) }
    private val dark = gf.createPaint().apply { setColor(DARK); setStyle(Style.FILL) }
    private val whiteRing = gf.createPaint().apply { setColor(WHITE); setStyle(Style.STROKE); setStrokeWidth(2f * density) }
    private val darkRing = gf.createPaint().apply { setColor(DARK); setStyle(Style.STROKE); setStrokeWidth(2f * density) }
    private val path = gf.createPath()

    fun drawStart(canvas: Canvas, x: Float, y: Float) {
        canvas.drawCircle(x.toInt(), y.toInt(), r.toInt(), green)
        canvas.drawCircle(x.toInt(), y.toInt(), r.toInt(), whiteRing)
        path.clear()
        path.moveTo(x - r * 0.32f, y - r * 0.52f)
        path.lineTo(x + r * 0.58f, y)
        path.lineTo(x - r * 0.32f, y + r * 0.52f)
        path.close()
        canvas.drawPath(path, white)
    }

    fun drawFinish(canvas: Canvas, x: Float, y: Float) {
        canvas.drawCircle(x.toInt(), y.toInt(), r.toInt(), white)
        canvas.drawCircle(x.toInt(), y.toInt(), r.toInt(), darkRing)
        // 3 × 3 checkered field, dark corners and center
        val c = r * 0.42f
        path.clear()
        for (row in 0..2) for (col in 0..2) if ((row + col) % 2 == 0) {
            val left = x + (col - 1.5f) * c; val top = y + (row - 1.5f) * c
            path.moveTo(left, top)
            path.lineTo(left + c, top)
            path.lineTo(left + c, top + c)
            path.lineTo(left, top + c)
            path.close()
        }
        canvas.drawPath(path, dark)
    }

    companion object {
        private const val START = 0xFF2E7D32.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val DARK = 0xFF212121.toInt()

        /**
         * Where to draw start (x, y) and finish (x, y). On a round tour both lie on top of each other: then they are
         * put side by side on the screen, start left, also on a map turned by [rotationDeg] (clockwise).
         */
        fun place(sx: Float, sy: Float, fx: Float, fy: Float, size: Float, rotationDeg: Float): FloatArray {
            if (hypot(fx - sx, fy - sy) >= size) return floatArrayOf(sx, sy, fx, fy)
            val mx = (sx + fx) / 2; val my = (sy + fy) / 2
            // The screen's horizontal in map coordinates
            val a = Math.toRadians(-rotationDeg.toDouble())
            val dx = (cos(a) * size / 2).toFloat(); val dy = (sin(a) * size / 2).toFloat()
            return floatArrayOf(mx - dx, my - dy, mx + dx, my + dy)
        }
    }
}
