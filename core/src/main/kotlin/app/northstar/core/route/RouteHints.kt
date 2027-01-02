package app.northstar.core.route

import app.northstar.core.nav.Hint
import app.northstar.core.nav.Hints
import app.northstar.core.nav.RoundaboutHint
import app.northstar.core.nav.RoundaboutPass
import app.northstar.core.nav.TurnHint

/** The router's hints for a roundabout begin up to this far before the ring … */
private const val BEFORE_RING_M = 45.0
/** … and end this far behind it. */
private const val BEHIND_RING_M = 5.0
/** Without the roundabout from the map: the router's hints this close to its "roundabout" are about the same one. */
private const val SAME_PLACE_M = 25.0

/**
 * The next two instructions of the route. [passes]: the roundabouts on it, from the map. The router often splits one up ("slight
 * right", then "exit 3" 12 m later) or doesn't name it at all; here each of them is one hint. The curves of the road are left
 * out: the corner of a turn is one too, and would be announced twice.
 */
fun RouteGuidance.hints(alongM: Double, passes: List<RoundaboutPass>): Hints? {
    val found = ArrayList<Pair<Double, (Double) -> Hint>>(3)
    fun ring(m: Double) = passes.firstOrNull { m in it.startM - BEFORE_RING_M..it.endM + BEHIND_RING_M }
    for (p in passes) if (p.endM > alongM) {
        val steps = stepsWithin(p.startM - BEFORE_RING_M, p.endM + BEHIND_RING_M)
        // Out of the last one with the track: the router doesn't know that exit, and a number here is about another ring close by
        val exit = if (endsOnTrack && lengthM - p.endM < RoundaboutJoin.BEHIND_RING_M + BEHIND_RING_M) p.exit else steps.firstNotNullOfOrNull { it.exit } ?: p.exit
        found += p.startM to { m -> RoundaboutHint(p, exit, m, steps.lastOrNull { it.street != null }?.street) }
        if (found.size == 2) break
    }
    var turns = 0
    var last: Pair<Double, RouteStep>? = null
    for ((at, step) in stepsFrom(alongM)) {
        if (step.maneuver != Maneuver.ARRIVE) {
            if (ring(at) != null) continue
            val l = last
            if (l != null && at - l.first <= SAME_PLACE_M && (l.second.maneuver == Maneuver.ROUNDABOUT) != (step.maneuver == Maneuver.ROUNDABOUT)) {
                // Two about one roundabout: the one that says so stays
                if (step.maneuver == Maneuver.ROUNDABOUT) { found.removeAt(found.lastIndex); found += l.first to { m -> TurnHint(step, m) }; last = l.first to step }
                continue
            }
        }
        if (turns == 2) break
        found += at to { m -> TurnHint(step, m) }
        last = at to step
        turns++
    }
    found.sortBy { it.first }
    val (at, next) = found.firstOrNull() ?: return null
    val from = maxOf(alongM, at)
    return Hints(next(maxOf(0.0, at - alongM)), found.getOrNull(1)?.let { (m, then) -> then(maxOf(0.0, m - from)) })
}
