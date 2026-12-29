package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.bearingDegrees
import app.northstar.core.distanceMeters

/** The nearest fuel station, on a followed track or not: straight distance and direction from the rider. */
data class NearestFuel(val station: FuelStation, val distanceM: Double, val bearingDeg: Double) {

    /** Does the range reach it? The road there is longer than the straight line: reckoned with [MOUNTAIN_DETOUR]. Null without a range. */
    fun level(rangeKm: Double): FuelLevel? = FuelCheck.check(rangeKm, distanceM * MOUNTAIN_DETOUR / 1000, null, stationsKnown = true)?.level

    /**
     * Worth showing beside the next station on the followed track ([next], null = none known): off the track or behind the
     * rider, and even by road ([DETOUR]) clearly nearer. [toTrackM]: way back to the track, when off it.
     * [shown]: it is on the screen already and stays until it isn't nearer at all, so it doesn't come and go with every fix.
     */
    fun isNearerThan(next: Ahead<FuelStation>?, toTrackM: Double = 0.0, shown: Boolean = false): Boolean {
        if (next == null) return true
        // The same station as a point and as an area in the map: read by two searches, a few meters apart
        if (distanceMeters(GeoPoint(station.lat, station.lon), GeoPoint(next.item.lat, next.item.lon)) < SAME_M) return false
        return distanceM * DETOUR + (if (shown) 0.0 else CLEARLY_M) <= toTrackM + next.distanceM + next.offsetM
    }

    companion object {
        /** Usual way by road, for comparing two stations. */
        const val DETOUR = 1.4

        /**
         * For the warning color, rather too early than too late: in the Pyrenees above 800 m almost three of four ways by road to the
         * nearest station are shorter than this (6035 routes of the offline router: median 1.8, 75 % up to 2.6; below 400 m 1.4 and 1.7).
         */
        const val MOUNTAIN_DETOUR = 2.5
        private const val SAME_M = 150.0
        private const val CLEARLY_M = 1_000.0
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
