package app.northstar.core.nav

import kotlin.math.max

/**
 * On the way back to a track ([LeftTrack]) the rider may simply go on along it instead of riding to the place the route
 * leads to. Tells when: they rode [ENOUGH_M] along the track in its direction (or came to it on the route and left that
 * riding on the track itself: then at once, or the route would be missed for a few seconds), and
 * - they are past the place ([targetM]) and nothing is left out that they haven't ridden or chosen to skip, or
 * - the route goes elsewhere (no progress on it meanwhile).
 * A route may use a later part of the track itself on its way: that is no reason to skip what lies before.
 */
class TrackRejoin(private val reversed: Boolean, private val targetM: Double, turnOffM: Double) {
    /** Up to here the track is ridden, or left out by the rider's choice. */
    private val knownM = if (reversed) minOf(targetM, turnOffM) else max(targetM, turnOffM)
    private var startM: Double? = null
    private var bestM = 0.0
    /** At [startM] the rider was on the route. */
    private var fromRoute = false
    private var routeM = 0.0
    private var lastRoute: Any? = null
    private var lastDoneM = 0.0

    /**
     * [alongM]: where on the track the rider is, null = beside it. [doneM]: ridden of [route], null = off it. [close]: right
     * on the track, not on a road that leads away from it.
     * True once the track is what they follow.
     */
    fun update(alongM: Double?, route: Any, doneM: Double?, close: Boolean = false): Boolean {
        val step = if (doneM != null && route === lastRoute) doneM - lastDoneM else 0.0
        lastRoute = route.takeIf { doneM != null }; lastDoneM = doneM ?: 0.0
        val start = startM
        if (alongM == null) { startM = null; return false }
        val m = if (start == null) 0.0 else ahead(start, alongM)
        // Riding back along it, or suddenly on another part of it
        if (start == null || m < bestM - BACK_M || m > bestM + JUMP_M) { startM = alongM; bestM = 0.0; routeM = 0.0; fromRoute = doneM != null; return false }
        bestM = max(bestM, m)
        if (step in 0.0..JUMP_M) routeM += step
        if (m < if (fromRoute && doneM == null && close) LEFT_ROUTE_M else ENOUGH_M) return false
        val leavesOutM = ahead(knownM, start)
        return ahead(targetM, alongM) >= 0 && leavesOutM <= NEAR_M || routeM < m / 2 && LeftTrack.nearestFirst(leavesOutM)
    }

    /** From [a] to [b] in the riding direction. */
    private fun ahead(a: Double, b: Double) = if (reversed) a - b else b - a

    private companion object {
        const val ENOUGH_M = 100.0
        /** The route counts as left from 30 m beside it. */
        const val LEFT_ROUTE_M = 25.0
        const val BACK_M = 25.0
        const val JUMP_M = 200.0
        const val NEAR_M = 100.0
    }
}
