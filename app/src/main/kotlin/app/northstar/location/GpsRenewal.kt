package app.northstar.location

/**
 * Asks for positions again once location is switched on in Android. Android 16 never serves a request made while it is off, not
 * even after it is on: Northstar would search for GPS until the rider leaves the app and comes back.
 *
 * Android may tell about the switch a moment before it serves new requests, so this asks again until a position arrives.
 */
internal class GpsRenewal(
    private val isOn: () -> Boolean,
    private val request: () -> Unit,
    private val later: (ms: Long, run: () -> Unit) -> Unit,
) {
    /** Changes with every switch: what is still planned from before no longer counts. */
    private var switch = 0
    private var waiting = false

    /** Location was switched on or off. */
    fun locationSwitched() {
        val mine = ++switch
        waiting = isOn()
        if (!waiting) return
        request()
        for (ms in AGAIN_MS) later(ms) { if (waiting && mine == switch) request() }
    }

    /** A position: the request is served. */
    fun arrived() { waiting = false }

    private companion object {
        /** After these times, if nothing has arrived by then. */
        val AGAIN_MS = listOf(2_000L, 10_000L)
    }
}
