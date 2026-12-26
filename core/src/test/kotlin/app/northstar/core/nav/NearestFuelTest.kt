package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NearestFuelTest {
    private val here = GeoPoint(46.0, 14.5)
    private fun at(bearing: Double, km: Double, from: GeoPoint = here) = destination(from, bearing, km * 1000)
    private fun station(name: String, bearing: Double, km: Double) = at(bearing, km).let { FuelStation(it.lat, it.lon, name) }

    @Test
    fun `nearest station with distance and direction`() {
        val area = FuelArea(here, 10_000.0, listOf(station("far", 0.0, 6.0), station("near", 90.0, 2.0)))
        val n = assertNotNull(area.nearest(here))
        assertEquals("near", n.station.name)
        assertEquals(2_000.0, n.distanceM, 1.0)
        assertEquals(90.0, n.bearingDeg, 0.1)
        assertEquals("far", area.nearest(at(0.0, 4.0))!!.station.name, "changes while riding")
    }

    @Test
    fun `read wider until a station is well inside`() {
        fun radii(vararg s: FuelStation): Pair<List<Double>, FuelArea> {
            val asked = mutableListOf<Double>()
            return FuelArea.find(here) { asked += it; s.toList() }.let { asked to it }
        }
        assertEquals(listOf(10_000.0), radii(station("a", 0.0, 3.0)).first)
        // 8 km away: inside the first radius, but too close to its edge
        assertEquals(listOf(10_000.0, 25_000.0), radii(station("a", 0.0, 8.0)).first)
        val (asked, area) = radii(station("a", 0.0, 45.0))
        assertEquals(FuelArea.RADII_M, asked)
        assertEquals("a", area.nearest(here)?.station?.name)
        assertNull(radii(station("a", 0.0, 51.0)).second.nearest(here), "the corners of the tiles are not complete")
    }

    @Test
    fun `read again only when an unread station could be nearer`() {
        val area = FuelArea(here, 10_000.0, listOf(station("a", 0.0, 3.0)))
        assertTrue(area.isGoodFor(here))
        assertTrue(area.isGoodFor(at(0.0, 6.0)), "3 km past the station")
        assertTrue(area.isGoodFor(at(180.0, 3.0)))
        assertFalse(area.isGoodFor(at(180.0, 4.0)), "7 km back, 6 km to the edge")
        assertFalse(area.isGoodFor(at(180.0, 400.0)), "a jump")
        assertNull(area.nearest(at(180.0, 400.0)))
    }

    @Test
    fun `not read for every fix with nothing around or only at the edge`() {
        val none = FuelArea(here, 50_000.0, emptyList())
        assertNull(none.nearest(here))
        assertTrue(none.isGoodFor(at(90.0, 4.0)))
        assertFalse(none.isGoodFor(at(90.0, 6.0)))
        val edge = FuelArea(here, 50_000.0, listOf(station("a", 0.0, 49.9)))
        assertTrue(edge.isGoodFor(at(180.0, 0.5)))
        assertFalse(edge.isGoodFor(at(180.0, 1.5)))
    }

    @Test
    fun `range against the road, longer than the straight line`() {
        val n = NearestFuel(FuelStation(46.0, 14.5, null), 50_000.0, 0.0) // about 70 km by road
        assertEquals(FuelLevel.SHORT, n.level(60.0))
        assertEquals(FuelLevel.TIGHT, n.level(80.0))
        assertEquals(FuelLevel.OK, n.level(120.0))
        assertNull(n.level(Double.NaN))
    }
}
