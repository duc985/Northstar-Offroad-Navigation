package app.northstar.core.nav

/**
 * Tells from the GPS's own positions that the rider is under way while a simulated or replayed ride moves the map: then the
 * arrow is somewhere else than the rider, on the road the worst that can happen. Several fixes in a row, a single wrong
 * speed indoors is no ride.
 */
class RealRide {
    private var since: Long? = null
    private var lastMs = 0L

    /** One fix of the receiver; true once it has been riding for [RIDING_MS]. */
    fun update(fix: GpsFix): Boolean {
        val now = fix.receivedAtMs
        val riding = !fix.simulated && (fix.speedMps ?: 0.0) >= RIDING_MPS && (fix.accuracyM ?: Double.MAX_VALUE) <= MAX_ACCURACY_M
        val start = since?.takeIf { now - lastMs in 0..MAX_GAP_MS }
        lastMs = now
        since = if (riding) start ?: now else null
        return riding && start != null && now - start >= RIDING_MS
    }

    companion object {
        /** 11 km/h: faster than on foot. */
        const val RIDING_MPS = 3.0
        const val RIDING_MS = 3_000L
        /** A receiver that has only just started delivers such speeds while standing too. */
        const val MAX_ACCURACY_M = 25.0
        const val MAX_GAP_MS = 3_000L
    }
}
