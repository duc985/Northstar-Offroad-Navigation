package app.northstar.core.route

import app.northstar.core.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RerouteHoldTest {
    private val far = 20_000.0
    private fun kmh(v: Double) = v / 3.6

    @Test
    fun `slow at a fuel station holds, riding on releases`() {
        val h = RerouteHold()
        assertFalse(h.update(kmh(60.0), nearStop = true, far, 0), "just riding past")
        assertTrue(h.update(kmh(8.0), nearStop = true, far, 1_000))
        assertTrue(h.update(0.0, nearStop = true, far, 300_000), "refuelling takes as long as it takes")
        assertTrue(h.update(kmh(25.0), nearStop = true, far, 301_000), "a GPS spike")
        assertTrue(h.update(0.0, nearStop = true, far, 302_000))
        assertTrue(h.update(kmh(20.0), nearStop = true, far, 310_000))
        assertFalse(h.update(kmh(30.0), nearStop = false, far, 315_000))
        assertFalse(h.update(kmh(50.0), nearStop = false, far, 316_000))
    }

    @Test
    fun `slow elsewhere doesn't hold, close to the destination it does`() {
        val h = RerouteHold()
        assertFalse(h.update(0.0, nearStop = false, far, 0))
        assertTrue(h.update(0.0, nearStop = false, 250.0, 1_000))
        assertFalse(h.update(kmh(5.0), nearStop = false, 900.0, 2_000), "wandered off slowly")
    }

    @Test
    fun `with the gate - no new route while refuelling, time to get back afterwards`() {
        val h = RerouteHold(); val g = RerouteGate()
        var t = 0L
        fun step(speed: Double, near: Boolean): Boolean { t += 1_000; return g.update(!h.update(speed, near, far, t), t) }
        repeat(600) { assertFalse(step(0.5, true)) }
        // Leaves off the route: 5 s until released, then the gate's 6 s
        val at = (1..30).first { step(kmh(40.0), false) }
        assertEquals(12, at)
    }

    @Test
    fun `fuel stations and car parks, as point and as area`() {
        val p = GeoPoint(46.0, 14.5)
        val fuel = assertNotNull(StopPlace.of("amenity", "fuel", listOf(p)))
        assertTrue(fuel.isNear(GeoPoint(46.0008, 14.5)))   // 89 m
        assertFalse(fuel.isNear(GeoPoint(46.0012, 14.5)))  // 134 m
        // A car park of 400 × 310 m
        val lot = assertNotNull(StopPlace.of("amenity", "parking", listOf(p, GeoPoint(46.0, 14.504), GeoPoint(46.0036, 14.504), GeoPoint(46.0036, 14.5))))
        assertTrue(lot.isNear(GeoPoint(46.0018, 14.502)), "in the middle")
        assertTrue(lot.isNear(GeoPoint(45.9996, 14.502)), "45 m outside")
        assertFalse(lot.isNear(GeoPoint(45.999, 14.502)), "111 m outside")
        assertNull(StopPlace.of("amenity", "cafe", listOf(p)))
        assertFalse(StopPlace(emptyList(), 100.0).isNear(p))
    }
}
