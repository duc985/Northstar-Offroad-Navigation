package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.angleDiff
import app.northstar.core.bearingDegrees
import app.northstar.core.gpx.Track
import kotlin.math.abs

enum class CurveSeverity { EASY, MEDIUM, HARD }

/**
 * A curve of the track in travel direction.
 * @param startM / [endM] distance along the track in travel direction (0 = start of travel)
 * @param angleDeg signed total heading change: negative = left, positive = right
 * @param shape heading changes per [CurveDetector.STEP_M] through the curve (for drawing the curve icon)
 */
data class Curve(val startM: Double, val endM: Double, val angleDeg: Double, val shape: List<Double>) {
    val isLeft: Boolean get() = angleDeg < 0
    val severity: CurveSeverity
        get() = when {
            abs(angleDeg) >= 110 -> CurveSeverity.HARD
            abs(angleDeg) >= 60 -> CurveSeverity.MEDIUM
            else -> CurveSeverity.EASY
        }
}

/**
 * Finds curves from the track geometry alone (no routing) – similar to DMD2's
 * "Next Curve Geometry" for off-road trails.
 *
 * The track is resampled every [STEP_M] m; the heading over [SPAN_M] m before and after each sample
 * gives the local turn rate, which filters GPX zig-zag noise. Consecutive samples turning in the same
 * direction form a curve; curves with less than [MIN_ANGLE_DEG] total turn are ignored.
 */
class CurveDetector(track: Track, reversed: Boolean, /** Where bends don't count: they belong to a roundabout ([TrackRoundabouts.bends]). */ without: List<ClosedRange<Double>> = emptyList()) {

    val curves: List<Curve>

    private val length = track.lengthMeters

    init {
        val samples = (0..(length / STEP_M).toInt()).map { i ->
            val d = if (reversed) length - i * STEP_M else i * STEP_M
            track.poseAt(d).let { GeoPoint(it.lat, it.lon) }
        }
        // Heading at each sample over ±SPAN_M (bearing from sample-k to sample+k)
        val k = (SPAN_M / STEP_M).toInt()
        val heading = DoubleArray(samples.size) { i ->
            val a = samples[(i - k).coerceAtLeast(0)]; val b = samples[(i + k).coerceAtMost(samples.size - 1)]
            if (a == b) Double.NaN else bearingDegrees(a, b)
        }
        // Turn per step (degrees), smoothed heading differences
        val turn = DoubleArray(samples.size) { i ->
            if (i == 0 || heading[i].isNaN() || heading[i - 1].isNaN()) 0.0 else angleDiff(heading[i - 1], heading[i])
        }

        for (r in without) for (i in (r.start / STEP_M).toInt().coerceAtLeast(0)..(r.endInclusive / STEP_M).toInt().coerceAtMost(turn.size - 1)) if (i * STEP_M in r) turn[i] = 0.0

        val found = mutableListOf<Curve>()
        var i = 0
        while (i < turn.size) {
            if (abs(turn[i]) < MIN_TURN_PER_STEP) { i++; continue }
            val sign = if (turn[i] < 0) -1 else 1
            val start = i
            var total = 0.0
            val shape = mutableListOf<Double>()
            var quiet = 0
            while (i < turn.size) {
                val t = turn[i]
                if (t * sign >= MIN_TURN_PER_STEP) { quiet = 0 } else if (++quiet > MAX_QUIET_STEPS) break
                total += t; shape += t
                i++
            }
            val end = i - quiet
            if (abs(total) >= MIN_ANGLE_DEG) {
                // The turn of sample i reflects the geometry ±SPAN_M around it → shift start back
                found += Curve(
                    startM = ((start - k) * STEP_M).coerceAtLeast(0.0),
                    endM = ((end + k) * STEP_M).coerceAtMost(length),
                    angleDeg = total,
                    shape = shape.dropLast(quiet),
                )
            }
        }
        curves = found
    }

    /**
     * Curve to show at [doneM] (distance along the track in travel direction): the current curve until
     * its middle is passed (long hairpins stay visible), then the next one.
     */
    fun nextCurve(doneM: Double): Curve? {
        // binary search for the first curve whose middle lies ahead
        var lo = 0; var hi = curves.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if ((curves[mid].startM + curves[mid].endM) / 2 <= doneM) lo = mid + 1 else hi = mid
        }
        return curves.getOrNull(lo)
    }

    /**
     * The curve following [next] if it comes soon after it: with the way from [doneM], or from the start of [next] where that
     * is still ahead, to its start. Null with more than [SOON_M] in between – then the rider sees it as the next one in time.
     */
    fun soonAfter(next: Curve, doneM: Double): CurveAhead? {
        val c = curves.getOrNull(curves.indexOf(next) + 1) ?: return null
        val m = c.startM - maxOf(doneM, next.startM)
        return if (m <= SOON_M) CurveAhead(c, m.coerceAtLeast(0.0)) else null
    }

    companion object {
        const val STEP_M = 10.0
        const val SPAN_M = 20.0
        const val MIN_TURN_PER_STEP = 3.0
        const val MAX_QUIET_STEPS = 2
        const val MIN_ANGLE_DEG = 35.0
        const val SOON_M = 300.0
    }
}
