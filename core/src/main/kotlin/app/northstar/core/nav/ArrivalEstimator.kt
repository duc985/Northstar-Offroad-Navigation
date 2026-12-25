package app.northstar.core.nav

/**
 * Riding time to the end of the track from the rider's own pace, kept apart by surface: an hour of asphalt says little
 * about the trail behind it. It starts with the rough averages of [RideTime], which count like [PRIOR_S] of riding, and
 * follows the last [MEMORY_S] or so ridden on each surface. Stops (below [minMovingMps]) and gaps in the fixes don't
 * count, so a break doesn't stretch the estimate; breaks still to come are not in it.
 */
class ArrivalEstimator(private val minMovingMps: Double = 2.0, private val maxGapS: Double = 10.0) {
    private class Pace(kmh: Double) {
        val prior = kmh / 3.6
        var s = 0.0
        var m = 0.0
        val mps: Double get() = (m + prior * PRIOR_S) / (s + PRIOR_S)
    }

    private val paces = mapOf(
        SurfaceGroup.UNPAVED to Pace(RideTime.OFFROAD_KMH),
        SurfaceGroup.PAVED to Pace(RideTime.ROAD_KMH),
        SurfaceGroup.UNKNOWN to Pace(RideTime.ROAD_KMH),
    )
    private var lastMs: Long? = null

    /** Feed one fix: its speed, monotonic receive time and the surface there; null = not on the track, says nothing about it. */
    @Synchronized
    fun update(speedMps: Double, atMs: Long, on: SurfaceGroup?) {
        val prev = lastMs
        lastMs = atMs
        if (prev == null || on == null || !speedMps.isFinite() || speedMps < minMovingMps) return
        val dt = (atMs - prev) / 1000.0
        if (dt <= 0 || dt > maxGapS) return
        val p = paces.getValue(on)
        p.s += dt; p.m += speedMps * dt
        if (p.s > MEMORY_S) { val keep = MEMORY_S / p.s; p.s *= keep; p.m *= keep }
    }

    /** Pace on [group] in m/s. */
    @Synchronized
    fun mps(group: SurfaceGroup): Double = paces.getValue(group).mps

    /** Seconds of riding for what is [left]. */
    fun secondsFor(left: SurfaceSplit): Double =
        left.unpavedM / mps(SurfaceGroup.UNPAVED) + left.pavedM / mps(SurfaceGroup.PAVED) + left.unknownM / mps(SurfaceGroup.UNKNOWN)

    companion object {
        const val PRIOR_S = 300.0
        const val MEMORY_S = 3600.0
    }
}
