package app.northstar.location

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GpsRenewalTest {
    /** Android: a request made while [serves] is false stays dead, also when it is true later. */
    private var on = false
    private var serves = false
    private var alive = false
    private var requests = 0
    private val planned = mutableListOf<Pair<Long, () -> Unit>>()
    private val renewal = GpsRenewal({ on }, { requests++; alive = serves }) { ms, run -> planned += ms to run }

    private fun pass(ms: Long) { planned.filter { it.first <= ms }.also { planned.removeAll(it) }.forEach { it.second() } }

    @Test
    fun `location switched on after the start`() {
        on = true; serves = true
        assertFalse(alive, "the request from the start")
        renewal.locationSwitched()
        assertTrue(alive)
    }

    @Test
    fun `the switch is told before Android serves new requests`() {
        on = true
        renewal.locationSwitched()
        assertFalse(alive)
        serves = true
        pass(2_000)
        assertTrue(alive)
    }

    @Test
    fun `nothing more once positions arrive`() {
        on = true; serves = true
        renewal.locationSwitched(); renewal.arrived()
        pass(60_000)
        assertEquals(1, requests)
    }

    @Test
    fun `not while location is off, and only the last switch counts`() {
        renewal.locationSwitched()
        assertEquals(0, requests)
        on = true; renewal.locationSwitched()
        on = false; renewal.locationSwitched()
        pass(60_000)
        assertEquals(1, requests)
        on = true; renewal.locationSwitched(); pass(60_000)
        assertEquals(4, requests, "at once and twice more")
        assertTrue(planned.isEmpty(), "then Android has the last word")
    }
}
