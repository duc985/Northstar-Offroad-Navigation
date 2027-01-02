package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.distanceMeters
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TurnRoundTest {
    private val here = GeoPoint(30.0, -30.0)
    private fun north(vararg m: Double) = m.map { destination(here, 0.0, it) }

    private fun line(route: List<GeoPoint>, heading: Double) = TurnRound.line(route, heading)?.split(',')?.map(String::toDouble)

    @Test
    fun `only a route that begins against the rider's course`() {
        val route = north(0.0, 10.0, 500.0)
        for (h in listOf(0.0, 45.0, 89.0, 271.0, 359.0)) { assertFalse(TurnRound.begins(route, h)); assertNull(line(route, h), "$h") }
        for (h in listOf(95.0, 180.0, 260.0)) {
            assertTrue(TurnRound.begins(route, h))
            // Across the road, 30 m behind the rider
            val (lon1, lat1, lon2, lat2, cost) = assertNotNull(line(route, h), "$h")
            val a = GeoPoint(lat1, lon1); val b = GeoPoint(lat2, lon2)
            assertEquals(30.0, distanceMeters(here, GeoPoint((lat1 + lat2) / 2, (lon1 + lon2) / 2)), 0.3)
            assertEquals(16.0, distanceMeters(a, b), 0.3); assertEquals(lat1, lat2, 2e-6)
            assertEquals(400.0, cost)
        }
    }

    @Test
    fun `none at the destination, without a line, or in a bend around the rider`() {
        assertNull(line(north(0.0, 90.0), 180.0))
        assertNull(line(emptyList(), 180.0)); assertNull(line(listOf(here), 180.0))
        assertNull(line(north(0.0, 15.0, 0.0, 15.0, 500.0), 180.0))
    }

    @Test
    fun `a way through a closed place is noticed`() {
        val route = north(0.0, 500.0)
        val on = destination(here, 0.0, 250.0); val beside = destination(on, 90.0, 60.0)
        fun nogo(p: GeoPoint) = "${p.lon},${p.lat},20"
        assertTrue(TurnRound.opens(route, nogo(beside) + "|" + nogo(on)))
        assertFalse(TurnRound.opens(route, nogo(beside))); assertFalse(TurnRound.opens(route, null))
    }
}
