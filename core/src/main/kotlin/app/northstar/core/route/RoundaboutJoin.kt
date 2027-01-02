package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.angleDiff
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.Roundabout
import app.northstar.core.nav.TrackJoin
import app.northstar.core.nav.poseAt
import kotlin.math.abs
import kotlin.math.ceil

/**
 * A route to a place of a track that lies on a roundabout. The router leads to exactly that place: once around the ring, if the
 * rider comes in just behind it, and the "exit" it tells only counts the exits on the way there. Where the track goes on is what
 * the rider has to know. So the route changes over to the track as soon as it meets it on the ring, and leaves the ring with it.
 */
object RoundaboutJoin {
    /** The track runs into the ring this close behind the place. */
    private const val BEFORE_RING_M = 60.0
    private const val ON_RING_M = 10.0
    /** The joined route ends this far outside the ring: the track is followed again 30 m before that, with the ring behind the rider. */
    internal const val BEHIND_RING_M = 45.0
    /** A recorded track is not exactly on the road. */
    private const val SAME_ROAD_M = 15.0
    private const val SAME_WAY_DEG = 45.0
    private const val STEP_M = 3.0
    private const val MAX_RING_M = 800.0

    /**
     * [route], computed to [alongM] on [track], over one of the [roundabouts] there and out of it with the track; [Route.ontoTrackM]
     * tells where on the track it ends then. The same [route] if the track doesn't go through a roundabout at this place.
     */
    fun join(route: Route, track: Track, reversed: Boolean, alongM: Double, roundabouts: List<Roundabout>): Route {
        val from = alongM.coerceIn(0.0, track.lengthMeters)
        val at = track.poseAt(from).let { GeoPoint(it.lat, it.lon) }
        val ring = roundabouts.minByOrNull { distanceMeters(at, it.middle) - it.radiusM } ?: return route
        val onM = onRing(track, reversed, from, ring) ?: return route
        val toM = behindRing(track, reversed, onM, ring)
        val line = route.toTrack("route")
        val meet = meeting(line, track, reversed, from, toM, ring)
        val cutM = meet?.first ?: line.lengthMeters
        val points = route.points.filterIndexedTo(ArrayList()) { i, _ -> line.cumulativeMeters[i] <= cutM }
        val kept = points.size
        fun add(p: TrackPoint) { if (distanceMeters(points.last().toGeoPoint(), p.toGeoPoint()) >= 0.5) points += p }
        for (p in part(track, reversed, meet?.second ?: from, toM)) add(p)
        if (points.size < 2) return route
        // What the router says about this ring ends where its route did: a number too high, or even "U-turn" for going all the way round
        val own = route.steps.lastOrNull { (it.maneuver == Maneuver.ROUNDABOUT || it.maneuver == Maneuver.UTURN) && distanceMeters(route.points[it.pointIndex].toGeoPoint(), ring.middle) <= ring.radiusM + BEHIND_RING_M }
        val steps = route.steps.mapNotNull { s ->
            if (s === own) RouteStep(minOf(s.pointIndex, kept - 1), Maneuver.ROUNDABOUT) else s.takeIf { it.maneuver != Maneuver.ARRIVE && it.pointIndex < kept }
        }
        return Route(points, steps, route.durationS, ontoTrackM = toM)
    }

    /** Where the track comes onto the [ring], at [from] or shortly behind it. */
    private fun onRing(track: Track, reversed: Boolean, from: Double, ring: Roundabout): Double? =
        along(track, reversed, from, BEFORE_RING_M).firstOrNull { beside(track, it, ring) <= ON_RING_M }

    /** Where the track has left the [ring], or its end. */
    private fun behindRing(track: Track, reversed: Boolean, onM: Double, ring: Roundabout): Double {
        val way = along(track, reversed, onM, MAX_RING_M)
        return way.firstOrNull { beside(track, it, ring) >= BEHIND_RING_M } ?: way.last()
    }

    /** The first place on the ring where the route runs along the track, in its direction: along the route and along the track. */
    private fun meeting(line: Track, track: Track, reversed: Boolean, from: Double, toM: Double, ring: Roundabout): Pair<Double, Double>? {
        for (m in along(line, false, 0.0, line.lengthMeters)) {
            if (beside(line, m, ring) > ON_RING_M) continue
            val p = line.poseAt(m)
            val near = TrackJoin.nearest(track, p.lat, p.lon, minOf(from, toM), maxOf(from, toM)) ?: continue
            if (near.distanceM > SAME_ROAD_M) continue
            val heading = track.poseAt(near.alongM).bearingDeg + if (reversed) 180 else 0
            if (abs(angleDiff(p.bearingDeg, heading)) <= SAME_WAY_DEG) return m to near.alongM
        }
        return null
    }

    /** The points of the track between two places, both included, in riding order. */
    private fun part(track: Track, reversed: Boolean, a: Double, b: Double): List<TrackPoint> {
        fun end(m: Double) = track.poseAt(m).let { TrackPoint(it.lat, it.lon) }
        val inside = track.points.filterIndexed { i, _ -> track.cumulativeMeters[i].let { it > minOf(a, b) && it < maxOf(a, b) } }
        return listOf(end(a)) + (if (reversed) inside.reversed() else inside) + end(b)
    }

    /** Every [STEP_M] from [from] on, at most [forM]; the end of the track is the last one. */
    private fun along(track: Track, reversed: Boolean, from: Double, forM: Double): Sequence<Double> {
        val length = minOf(forM, if (reversed) from else track.lengthMeters - from)
        return (0..ceil(length / STEP_M).toInt()).asSequence().map { i -> minOf(i * STEP_M, length).let { if (reversed) from - it else from + it } }
    }

    private fun beside(track: Track, m: Double, ring: Roundabout): Double =
        distanceMeters(track.poseAt(m).let { GeoPoint(it.lat, it.lon) }, ring.middle) - ring.radiusM

    private val Roundabout.middle get() = GeoPoint(lat, lon)
}
