package app.northstar.core.nav

/**
 * Smooth way from one zoom level to another: starts and ends gently, passes through every size in between and takes
 * longer for more levels. Times in ns, any monotonic clock.
 */
class ZoomGlide {
    private var from = 0.0
    private var startNs = 0L
    private var durationNs = 1.0

    /** Level the map is on its way to, null while it rests. */
    var target: Int? = null
        private set

    fun start(fromZoom: Double, to: Int, nowNs: Long) {
        from = fromZoom
        target = to
        startNs = nowNs
        durationNs = (FIRST_LEVEL_MS + (kotlin.math.abs(to - fromZoom) - 1).coerceIn(0.0, 3.0) * MORE_LEVELS_MS) * 1_000_000.0
    }

    fun stop() { target = null }

    /** Zoom to show at [nowNs]; exactly the target level at the end, which also ends the glide. Null while it rests. */
    fun at(nowNs: Long): Double? {
        val to = target ?: return null
        val t = ((nowNs - startNs) / durationNs).coerceIn(0.0, 1.0)
        if (t >= 1.0) { target = null; return to.toDouble() }
        return from + (to - from) * t * t * (3 - 2 * t)
    }

    private companion object {
        const val FIRST_LEVEL_MS = 900.0
        const val MORE_LEVELS_MS = 400.0
    }
}
