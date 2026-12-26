package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.bearingDegrees
import app.northstar.core.distanceMeters

/** The nearest fuel station without a followed track: straight distance and direction from the rider. */
data class NearestFuel(val station: FuelStation, val distanceM: Double, val bearingDeg: Double) {

    /** Does the range reach it? The road there is longer than the straight line: reckoned with [DETOUR]. Null without a range. */
    fun level(rangeKm: Double): FuelLevel? = FuelCheck.check(rangeKm, distanceM * DETOUR / 1000, null, stationsKnown = true)?.level

    companion object {
        const val DETOUR = 1.4
    }
}

/**
 * The map's fuel stations around [center], complete within [radiusM]. Read once and asked for every fix; [isGoodFor]
 * tells when the rider is so far from [center] that a station not read yet could be nearer.
 */
class FuelArea(val center: GeoPoint, val radiusM: Double, stations: List<FuelStation>) {
    private val stations = stations.filter { distanceMeters(center, GeoPoint(it.lat, it.lon)) <= radiusM }

    /** Null: none known, or [p] is outside (a jump: replayed ride, simulation). */
    fun nearest(p: GeoPoint): NearestFuel? {
        if (distanceMeters(center, p) > radiusM) return null
        val (station, d) = stations.map { it to distanceMeters(p, GeoPoint(it.lat, it.lon)) }.minByOrNull { it.second } ?: return null
        return NearestFuel(station, d, bearingDegrees(p, GeoPoint(station.lat, station.lon)))
    }

    fun isGoodFor(p: GeoPoint): Boolean {
        val moved = distanceMeters(center, p)
        // Also where the nearest one is close to the edge: not read again for every fix
        if (moved < MIN_MOVE_M) return true
        val d = nearest(p)?.distanceM ?: return moved < EMPTY_MOVE_M
        return moved + d <= radiusM
    }

    companion object {
        /** Read in these steps until a station is found well inside: in a town the smallest one does. */
        val RADII_M = listOf(10_000.0, 25_000.0, 50_000.0)
        private const val MIN_MOVE_M = 1_000.0
        private const val EMPTY_MOVE_M = 5_000.0

        /** The area around [center]; [read] returns at least the stations within the given radius. */
        inline fun find(center: GeoPoint, read: (radiusM: Double) -> List<FuelStation>): FuelArea {
            for (r in RADII_M) {
                val area = FuelArea(center, r, read(r))
                val d = area.nearest(center)?.distanceM
                // Within half the radius: the rider can go on for a while before it has to be read again
                if (r == RADII_M.last() || (d != null && d <= r / 2)) return area
            }
            error("no radius")
        }
    }
}
