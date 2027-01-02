package app.northstar.core.nav

import app.northstar.core.angleDiff
import app.northstar.core.normalizeDegrees

/**
 * Smooths the GPS heading for track-up.
 * - Below [minSpeedMps] (standing, walking pace) the GPS course is noise → keep the last heading.
 * - Otherwise exponential smoothing on the circle (359° → 1° does not swing through 180°). [alpha] is the
 *   weight of a new course per second: receivers with 5–10 fixes a second turn the map as calmly as 1 Hz.
 *   It decides how long the map lags behind a bend off the track: at 0.35 it took 4–5 s, at 0.75 about 1 s.
 */
class HeadingFilter(
    private val minSpeedMps: Double = 2.0, // ≈ 7 km/h
    private val alpha: Double = 0.75,
) {
    var heading: Double? = null
        private set

    /** @param dtSeconds time since the previous fix (gaps count as one second) */
    fun update(bearingDeg: Double?, speedMps: Double?, dtSeconds: Double = 1.0): Double? {
        if (bearingDeg == null || speedMps == null || !bearingDeg.isFinite() || !(speedMps >= minSpeedMps)) return heading
        val current = heading
        val a = if (dtSeconds >= 1.0) alpha else 1.0 - Math.pow(1.0 - alpha, dtSeconds.coerceAtLeast(0.0))
        heading = if (current == null) normalizeDegrees(bearingDeg)
        else normalizeDegrees(current + a * angleDiff(current, bearingDeg))
        return heading
    }

    fun reset() { heading = null }
}
