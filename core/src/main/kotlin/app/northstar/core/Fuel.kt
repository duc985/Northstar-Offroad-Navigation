package app.northstar.core

/**
 * Fuel left and range, estimated from tank size, consumption and the distance ridden since the last fill-up.
 * [bikeRangeKm]: the range the bike itself reports; then it counts, and the fuel left follows from it.
 */
data class FuelGauge(val tankL: Double, val litersPer100Km: Double, val sinceRefuelKm: Double, val bikeRangeKm: Double? = null) {
    val usedL: Double get() = sinceRefuelKm.coerceAtLeast(0.0) * litersPer100Km / 100
    val leftL: Double get() = (bikeRangeKm?.let { it * litersPer100Km / 100 } ?: (tankL - usedL)).coerceIn(0.0, tankL.coerceAtLeast(0.0))
    val fraction: Double get() = if (tankL > 0) leftL / tankL else 0.0
    val rangeKm: Double get() = bikeRangeKm ?: if (litersPer100Km > 0) leftL / litersPer100Km * 100 else 0.0
    /** Range with a full tank. */
    val maxRangeKm: Double get() = if (litersPer100Km > 0 && tankL > 0) tankL / litersPer100Km * 100 else 0.0

    /** Zone of the fuel that is left now. */
    val zone: FuelZone get() = zoneAt(rangeKm)

    /** Less than [RED_KM] left: red; up to half the tank's range: yellow; above: green. */
    private fun zoneAt(km: Double) = when {
        km < RED_KM -> FuelZone.RED
        km < maxRangeKm / 2 -> FuelZone.YELLOW
        else -> FuelZone.GREEN
    }

    /**
     * The tank gauge: the full range cut into segments of 50 km (the last one holds the rest), each in the color of its
     * zone and filled as far as the fuel reaches. A range too long for [MAX_SEGMENTS] gets longer segments (100 km …).
     */
    fun segments(): List<FuelSegment> {
        val max = maxRangeKm
        if (max <= 0 || !max.isFinite()) return emptyList()
        var step = SEGMENT_KM
        while (max / step > MAX_SEGMENTS) step *= 2
        return generateSequence(0.0) { it + step }.takeWhile { it < max - 1e-6 }.map { from ->
            val to = minOf(from + step, max)
            FuelSegment(from, to, zoneAt((from + to) / 2), ((rangeKm - from) / (to - from)).coerceIn(0.0, 1.0))
        }.toList()
    }

    companion object {
        const val SEGMENT_KM = 50.0
        const val RED_KM = 50.0
        const val MAX_SEGMENTS = 20
    }
}

enum class FuelZone { RED, YELLOW, GREEN }

/** Part of the tank gauge from [fromKm] to [toKm] of range; [filled] 0…1. */
data class FuelSegment(val fromKm: Double, val toKm: Double, val zone: FuelZone, val filled: Double)

/**
 * Distance ridden from GPS fixes. Standing jitter (below [minSpeedMps]), gaps longer than [maxGapS]
 * and jumps faster than [maxSpeedMps] don't count.
 */
class Odometer(
    private val minSpeedMps: Double = 1.5,
    private val maxGapS: Double = 10.0,
    private val maxSpeedMps: Double = 100.0,
) {
    private var last: GeoPoint? = null
    private var lastMs = 0L

    /** Adds one fix; returns the meters it adds to the distance. */
    fun add(lat: Double, lon: Double, speedMps: Double?, atMs: Long): Double {
        val p = GeoPoint(lat, lon)
        val prev = last
        val prevMs = lastMs
        last = p
        lastMs = atMs
        if (prev == null) return 0.0
        val dt = (atMs - prevMs) / 1000.0
        if (dt <= 0 || dt > maxGapS) return 0.0
        if (speedMps != null && speedMps < minSpeedMps) return 0.0
        val d = distanceMeters(prev, p)
        if (!d.isFinite() || d / dt > maxSpeedMps) return 0.0
        if (speedMps == null && d / dt < minSpeedMps) return 0.0
        return d
    }
}
