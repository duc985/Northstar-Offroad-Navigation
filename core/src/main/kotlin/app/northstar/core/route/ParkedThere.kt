package app.northstar.core.route

/**
 * Parked at the destination although the route's end was never reached: it lies on the road, the parking place beside it.
 * Without this the route would lead back there as soon as the rider leaves. A short stop (junction, asking the way) doesn't count.
 */
class ParkedThere(private val nearM: Double = 60.0, private val standingMps: Double = 1.0, private val forMs: Long = 20_000) {
    private var since: Long? = null

    /** Every position while a route is followed; true once the rider has been standing there long enough. */
    fun update(toDestinationM: Double, speedMps: Double, nowMs: Long): Boolean {
        if (toDestinationM > nearM || speedMps >= standingMps) { since = null; return false }
        val s = since ?: nowMs.also { since = it }
        return nowMs - s >= forMs
    }
}
