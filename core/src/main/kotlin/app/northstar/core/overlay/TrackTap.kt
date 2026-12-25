package app.northstar.core.overlay

import kotlin.math.hypot

/** Which of the drawn lines a finger meant. All values in one flat unit (the map layer uses Web Mercator, 0..1). */
object TrackTap {
    /** A line with its points and their bounds. */
    interface Line {
        val mx: DoubleArray
        val my: DoubleArray
        val minX: Double
        val maxX: Double
        val minY: Double
        val maxY: Double
    }

    /** Index of the line nearest to ([x], [y]), at most [tolerance] away; null if there is none. Of equally near ones the last, drawn on top. */
    fun nearest(lines: List<Line>, x: Double, y: Double, tolerance: Double): Int? {
        var best = tolerance
        var hit: Int? = null
        for ((i, l) in lines.withIndex()) {
            if (x < l.minX - best || x > l.maxX + best || y < l.minY - best || y > l.maxY + best) continue
            val d = distance(l, x, y)
            if (d <= best) { best = d; hit = i }
        }
        return hit
    }

    private fun distance(l: Line, x: Double, y: Double): Double {
        val n = l.mx.size
        if (n == 1) return hypot(l.mx[0] - x, l.my[0] - y)
        var best = Double.MAX_VALUE
        for (i in 1 until n) {
            val ax = l.mx[i - 1] - x; val ay = l.my[i - 1] - y
            val dx = l.mx[i] - l.mx[i - 1]; val dy = l.my[i] - l.my[i - 1]
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
            val px = ax + t * dx; val py = ay + t * dy
            best = minOf(best, px * px + py * py)
        }
        return kotlin.math.sqrt(best)
    }
}
