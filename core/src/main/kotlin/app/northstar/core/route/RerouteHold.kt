package app.northstar.core.route

import app.northstar.core.GeoPoint
import kotlin.math.cos
import kotlin.math.hypot

/**
 * "Quiet while refuelling": no new route while the rider rolls around a fuel station, a car park or close to the
 * destination – there the route is left all the time without anybody being lost. Holds while slower than [slowMps] near
 * such a place; ends once the rider is faster for [releaseMs] (or slow but away from it). [RerouteGate] then starts
 * counting anew, which leaves time to get back on the route.
 */
class RerouteHold(
    private val slowMps: Double = 10 / 3.6,
    private val releaseMs: Long = 5_000,
    private val destinationM: Double = 300.0,
) {
    private var holding = false
    private var fastSince: Long? = null

    /**
     * One navigation result: [nearStop] = at a fuel station or car park, [toDestinationM] = straight distance.
     * True = don't compute the route again now.
     */
    fun update(speedMps: Double, nearStop: Boolean, toDestinationM: Double, nowMs: Long): Boolean {
        if (speedMps < slowMps) {
            fastSince = null
            holding = nearStop || toDestinationM <= destinationM
        } else if (holding) {
            // A single fast fix is GPS noise while standing
            val since = fastSince ?: nowMs.also { fastSince = it }
            if (nowMs - since >= releaseMs) { holding = false; fastSince = null }
        }
        return holding
    }
}

/** A fuel station or car park from the map: a point or an outline ([points]); within [radiusM] of it counts as there. */
class StopPlace(private val points: List<GeoPoint>, private val radiusM: Double) {

    fun isNear(p: GeoPoint): Boolean {
        if (points.isEmpty()) return false
        // Flat coordinates in meters around p – exact enough for a few hundred meters
        val kx = M_PER_DEG * cos(Math.toRadians(p.lat))
        val xs = DoubleArray(points.size) { (points[it].lon - p.lon) * kx }
        val ys = DoubleArray(points.size) { (points[it].lat - p.lat) * M_PER_DEG }
        if (points.size == 1) return hypot(xs[0], ys[0]) <= radiusM
        var inside = false
        for (i in points.indices) {
            val j = (i + 1) % points.size
            if (segmentDistance(xs[i], ys[i], xs[j], ys[j]) <= radiusM) return true
            if ((ys[i] > 0) != (ys[j] > 0) && 0 < (xs[j] - xs[i]) * (0 - ys[i]) / (ys[j] - ys[i]) + xs[i]) inside = !inside
        }
        return inside
    }

    /** Distance of the origin to the segment a–b. */
    private fun segmentDistance(ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
        return hypot(ax + t * dx, ay + t * dy)
    }

    companion object {
        private const val M_PER_DEG = 111_320.0
        private const val FUEL_RADIUS_M = 100.0
        private const val PARKING_RADIUS_M = 60.0

        /** The place for OSM tags, null if it is neither a fuel station nor a car park. */
        fun of(key: String, value: String, points: List<GeoPoint>): StopPlace? = when {
            key != "amenity" -> null
            value == "fuel" || value == "charging_station" -> StopPlace(points, FUEL_RADIUS_M)
            value == "parking" || value == "motorcycle_parking" -> StopPlace(points, PARKING_RADIUS_M)
            else -> null
        }
    }
}
