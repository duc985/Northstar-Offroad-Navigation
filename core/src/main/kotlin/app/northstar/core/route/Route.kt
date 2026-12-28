package app.northstar.core.route

import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint

/** What kind of ways a route should use. */
enum class RouteProfile(val label: String) {
    /** Motorcycle on paved roads, small roads preferred over motorways. */
    ROAD("Road"),
    /** Tracks and unpaved roads preferred (where motor vehicles may go). */
    OFFROAD("Offroad"),
}

/** What to do at a route step. Left/right as seen in travel direction. */
enum class Maneuver {
    CONTINUE, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT,
    KEEP_LEFT, KEEP_RIGHT, UTURN, ROUNDABOUT, ARRIVE;

    /** Rough direction of the arrow in degrees (0 = straight on, negative = left); null for U-turn/roundabout/arrive. */
    val angleDeg: Double?
        get() = when (this) {
            CONTINUE -> 0.0
            SLIGHT_LEFT -> -40.0; LEFT -> -90.0; SHARP_LEFT -> -135.0
            SLIGHT_RIGHT -> 40.0; RIGHT -> 90.0; SHARP_RIGHT -> 135.0
            KEEP_LEFT -> -25.0; KEEP_RIGHT -> 25.0
            UTURN, ROUNDABOUT, ARRIVE -> null
        }
}

/**
 * One instruction of a route: at point [pointIndex] of [Route.points] do [maneuver]; [street] is the way taken there,
 * [exit] the exit to take in a roundabout (1 = first).
 */
data class RouteStep(val pointIndex: Int, val maneuver: Maneuver, val street: String? = null, val exit: Int? = null)

/**
 * A route from a router (BRouter, GraphHopper): its line and its turn instructions. The line is followed like a
 * GPX track ([toTrack]); [RouteGuidance] tells the next instruction from the position along it.
 */
class Route(
    val points: List<TrackPoint>,
    steps: List<RouteStep>,
    /** Travel time the router expects (s); null if it gives none. */
    val durationS: Double? = null,
) {
    init {
        require(points.size >= 2) { "route needs at least 2 points" }
    }

    /** Steps in order of the line, inside it, without "continue" doubles; always ends with [Maneuver.ARRIVE]. */
    val steps: List<RouteStep> = buildList {
        for (s in steps.sortedBy { it.pointIndex }) {
            if (s.pointIndex !in points.indices || s.maneuver == Maneuver.ARRIVE) continue
            add(s)
        }
        add(RouteStep(points.lastIndex, Maneuver.ARRIVE))
    }

    fun toTrack(name: String) = Track(name, points)
}

/** The next instruction ahead: [distanceM] from the position along the route; [after] the one following it, [afterM] behind it. */
data class StepAhead(val step: RouteStep, val distanceM: Double, val after: RouteStep?, val afterM: Double? = null)

/** Which instruction comes next, from the distance along the route ([app.northstar.core.nav.TrackMatch.alongM]). */
class RouteGuidance(route: Route) {
    private val track = route.toTrack("route")
    private val steps = route.steps
    /** Distance along the route of each step. */
    private val alongs = DoubleArray(steps.size) { track.cumulativeMeters[steps[it].pointIndex] }

    val lengthM: Double get() = track.lengthMeters

    /** The router's exit number of a roundabout between [fromM] and [toM]; null if it gives none there. */
    fun exitWithin(fromM: Double, toM: Double): Int? = steps.indices.firstOrNull { alongs[it] in fromM..toM && steps[it].exit != null }?.let { steps[it].exit }

    /** The next step more than [passedM] ahead of [alongM] (a step just passed doesn't flicker back). */
    fun ahead(alongM: Double, passedM: Double = 15.0): StepAhead? {
        // First step whose position is still ahead
        var lo = 0; var hi = alongs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (alongs[mid] <= alongM - passedM) lo = mid + 1 else hi = mid
        }
        // Skip a step sitting where the route starts (BRouter/GraphHopper "depart" hints)
        var idx = lo
        while (idx < steps.size && alongs[idx] < 1.0 && steps[idx].maneuver == Maneuver.CONTINUE) idx++
        if (idx >= steps.size) return null
        return StepAhead(steps[idx], (alongs[idx] - alongM).coerceAtLeast(0.0), steps.getOrNull(idx + 1), alongs.getOrNull(idx + 1)?.let { it - alongs[idx] })
    }
}
