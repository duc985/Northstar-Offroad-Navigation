package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.poseAt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor

/** "Other route": a second way to the same destination, and staying on it when the route is computed again. */
object RouteChoice {
    /** Lines closer than this are the same road. */
    private const val SAME_ROAD_M = 40.0
    private const val STEP_M = 20.0
    /** Less than this beside the chosen route is only another way round a block. */
    private const val MIN_APART_M = 300.0
    /** A second route has to look like one on the map: this share of it, this far away (share of its length). */
    private const val OTHER_SHARE = 0.15
    private const val OTHER_BESIDE_SHARE = 0.01
    private const val OTHER_BESIDE_MAX_M = 400.0
    /** The way the rider chose is kept, unless the router's best one from here is that much shorter. */
    private const val MAX_LONGER = 2.0

    /** How many meters of [line] are on other roads than [base]. */
    fun apartM(base: List<TrackPoint>, line: List<TrackPoint>): Double = Roads(base).apartM(line)

    /** The first of [routes] that is really another way than [current], the way still to go on the route under way; null = there is none. */
    fun other(current: List<TrackPoint>, routes: List<Route>): Route? {
        return routes.firstOrNull { r ->
            val length = r.toTrack("").lengthMeters
            val besideM = (length * OTHER_BESIDE_SHARE).coerceIn(SAME_ROAD_M, OTHER_BESIDE_MAX_M)
            // Both ways: a route that only leaves out a loop lies on the current one all along
            val apart = maxOf(Roads(current, besideM).apartM(r.points), Roads(r.points, besideM).apartM(current))
            apart >= maxOf(MIN_APART_M, OTHER_SHARE * length)
        }
    }

    /**
     * The one of [routes] (the router's best one first) that goes on along [chosen], the route the rider picked before. The
     * others are only asked for when the best one doesn't: each takes the router a while, and the rider is off the route.
     */
    fun like(chosen: List<TrackPoint>, routes: Sequence<Route>): Route {
        val all = routes.iterator()
        val best = all.next()
        val roads = Roads(chosen)
        val offM = roads.apartM(best.points)
        if (offM < MIN_APART_M) return best
        val longest = best.toTrack("").lengthMeters * MAX_LONGER
        val closest = all.asSequence().filter { it.toTrack("").lengthMeters <= longest }.map { it to roads.apartM(it.points) }.minByOrNull { it.second }
        return if (closest != null && offM - closest.second >= MIN_APART_M) closest.first else best
    }

    /** What is still to go of [track] at [alongM]; null = nothing. */
    fun rest(track: Track, alongM: Double): Track? {
        if (alongM >= track.lengthMeters) return null
        if (alongM <= 0) return track
        val here = track.poseAt(alongM).let { TrackPoint(it.lat, it.lon) }
        val ahead = track.points.filterIndexed { i, _ -> track.cumulativeMeters[i] > alongM }
        return if (ahead.isEmpty()) null else Track(track.name, listOf(here) + ahead)
    }

    /** [p] is at most about [maxM] beside [line]. */
    fun isOn(line: List<TrackPoint>, p: GeoPoint, maxM: Double): Boolean {
        var near = false
        sample(line) { at, _ -> if (!near && distanceMeters(at, p) <= maxM + STEP_M / 2) near = true }
        return near
    }

    /** Places of a line in a grid, to look up what is near without going through all of them. */
    private class Roads(line: List<TrackPoint>, private val besideM: Double = SAME_ROAD_M) {
        private val kLat = 111_195.0 / besideM
        private val kLon = kLat * cos(Math.toRadians(line.first().lat))
        private val cells = HashMap<Long, MutableList<GeoPoint>>()

        init { sample(line) { p, _ -> cells.getOrPut(key(row(p), col(p))) { ArrayList(4) } += p } }

        private fun row(p: GeoPoint) = floor(p.lat * kLat).toLong()
        private fun col(p: GeoPoint) = floor(p.lon * kLon).toLong()
        private fun key(row: Long, col: Long) = row * 100_000_007L + col

        private fun near(p: GeoPoint): Boolean {
            val r = row(p); val c = col(p)
            // East-west cells get narrower away from the first point: one more on each side
            for (dr in -1L..1L) for (dc in -2L..2L) if (cells[key(r + dr, c + dc)]?.any { distanceMeters(it, p) <= besideM } == true) return true
            return false
        }

        fun apartM(line: List<TrackPoint>): Double {
            var m = 0.0
            sample(line) { p, step -> if (!near(p)) m += step }
            return m
        }
    }

    /** Calls [at] about every [STEP_M] along [line] with the length it stands for. */
    private inline fun sample(line: List<TrackPoint>, at: (GeoPoint, Double) -> Unit) {
        at(line.first().toGeoPoint(), 0.0)
        for (i in 1 until line.size) {
            val a = line[i - 1]; val b = line[i]
            val d = distanceMeters(a.toGeoPoint(), b.toGeoPoint())
            val n = ceil(d / STEP_M).toInt().coerceAtLeast(1)
            for (k in 1..n) { val t = k.toDouble() / n; at(GeoPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t), d / n) }
        }
    }
}
