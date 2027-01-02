package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.angleDiff
import app.northstar.core.bearingDegrees
import app.northstar.core.destination
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.TrackPoint
import java.util.Locale
import kotlin.math.abs

/**
 * A route that begins with turning round, though the rider rides on: a way ahead is taken instead if it costs at most about
 * 500 m more. For that the router searches again with a line across the road right behind the rider that costs extra. Not with
 * that place closed: the router then takes the whole road away up to the next junctions, and the rider is put on another one.
 */
object TurnRound {
    /** In the router's costs, a meter of good road. Turning round costs another 60 (offroad) to 180 (road) in the profiles. */
    const val EXTRA_COST = 400
    private const val LOOK_M = 15.0
    private const val LINE_AT_M = 30.0
    /** To each side of the road. */
    private const val HALF_M = 8.0
    /** So close to the destination there is no other way worth it. */
    private const val MIN_ROUTE_M = 100.0

    /** Does [route] begin against the course [headingDeg]? */
    fun begins(route: List<GeoPoint>, headingDeg: Double): Boolean {
        val look = at(route, LOOK_M)?.first ?: return false
        return abs(angleDiff(headingDeg, bearingDegrees(route.first(), look))) > 90
    }

    /** The line across [route] right behind the rider as BRouter's "polylines"; null = the route doesn't begin with turning round. */
    fun line(route: List<GeoPoint>, headingDeg: Double): String? {
        if (!begins(route, headingDeg) || distanceMeters(route.first(), route.last()) < MIN_ROUTE_M) return null
        val (place, bearing) = at(route, LINE_AT_M) ?: return null
        // In a bend so tight that the line would reach the rider it says nothing about the direction
        if (distanceMeters(route.first(), place) < HALF_M * 2) return null
        val (l, r) = listOf(-90, 90).map { destination(place, bearing + it, HALF_M) }
        return String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f,%d", l.lon, l.lat, r.lon, r.lat, EXTRA_COST)
    }

    /**
     * Does [route] lead through one of the places closed by [nogos] ("lon,lat,radius|…")? On a road with both, BRouter only
     * sees the one that comes last, and that may be the line.
     */
    fun opens(route: List<GeoPoint>, nogos: String?): Boolean {
        val closed = nogos.orEmpty().split('|').mapNotNull { n -> n.split(',').mapNotNull(String::toDoubleOrNull).takeIf { it.size >= 2 }?.let { GeoPoint(it[1], it[0]) } }
        return RoadBlock.isOn(route.map { TrackPoint(it.lat, it.lon) }, closed)
    }

    /** The place [m] meters along [route] and the direction there. */
    private fun at(route: List<GeoPoint>, m: Double): Pair<GeoPoint, Double>? {
        var left = m
        for (i in 1 until route.size) {
            val a = route[i - 1]; val b = route[i]
            val d = distanceMeters(a, b)
            if (left <= d && d > 0) return GeoPoint(a.lat + (b.lat - a.lat) * left / d, a.lon + (b.lon - a.lon) * left / d) to bearingDegrees(a, b)
            left -= d
        }
        return null
    }
}
