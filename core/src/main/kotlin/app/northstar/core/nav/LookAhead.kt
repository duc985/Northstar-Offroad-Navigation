package app.northstar.core.nav

/**
 * Where the own position sits on the followed map, as a fraction of the map's height below its middle (negative: above).
 * Track-up shows more of the way ahead, north-up keeps the position in the middle. Panels at the bottom edge (recording,
 * warnings) push it up, so they never cover it.
 */
object LookAhead {
    private const val TRACK_UP = 0.25
    /** Highest place: above it hardly any way ahead would be left. */
    private const val HIGHEST = -0.3

    /** [coveredPx]: height covered at the bottom edge, 0 = nothing; [marginPx]: room for the arrow above it. */
    fun fraction(trackUp: Boolean, heightPx: Int, coveredPx: Int, marginPx: Int): Double {
        val wanted = if (trackUp) TRACK_UP else 0.0
        if (heightPx <= 0 || coveredPx <= 0) return wanted
        val free = 0.5 - (coveredPx + marginPx).toDouble() / heightPx
        return minOf(wanted, maxOf(free, HIGHEST))
    }
}
