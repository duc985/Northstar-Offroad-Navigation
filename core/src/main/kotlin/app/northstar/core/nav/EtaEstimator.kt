package app.northstar.core.nav

/**
 * Arrival time estimate from the average moving speed of the ride: stops (below [minMovingMps]) and
 * gaps in the fixes don't count, so a coffee break doesn't stretch the estimate. Until a minute of
 * riding is collected, the current speed stands in.
 */
class EtaEstimator(private val minMovingMps: Double = 2.0, private val maxGapS: Double = 10.0) {
    private var movingS = 0.0
    private var movingM = 0.0
    private var lastMs: Long? = null
    private var currentMps = 0.0

    /** Feed one fix: its speed and monotonic receive time. */
    fun update(speedMps: Double, atMs: Long) {
        val prev = lastMs
        lastMs = atMs
        currentMps = speedMps
        if (prev == null || !speedMps.isFinite()) return
        val dt = (atMs - prev) / 1000.0
        if (dt <= 0 || dt > maxGapS || speedMps < minMovingMps) return
        movingS += dt
        movingM += speedMps * dt
    }

    /** Average moving speed, or the current speed while there is less than a minute of riding. */
    val averageMps: Double?
        get() = when {
            movingS >= MIN_SAMPLE_S -> movingM / movingS
            currentMps >= minMovingMps -> currentMps
            else -> null
        }

    /** Seconds until [remainingM] are ridden, null while standing at the start. */
    fun secondsFor(remainingM: Double): Double? = averageMps?.let { remainingM / it }

    private companion object { const val MIN_SAMPLE_S = 60.0 }
}
