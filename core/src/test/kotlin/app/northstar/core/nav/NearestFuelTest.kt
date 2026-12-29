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

    private fun next(s: FuelStation, km: Double, offKm: Double) = Ahead(s, km * 1000, offKm * 1000)

    @Test
    fun `beside a track only a clearly nearer station`() {
        val near = NearestFuel(station("Repsol", 200.0, 4.1), 4_100.0, 200.0)
        val far = station("Petrolis", 0.0, 30.0)
        // The field test of 0.7.6: 38 km along the track +3.9 km, another one 4.1 km away; and 0.9 +4.9 km against 1.9 km
        assertTrue(near.isNearerThan(next(far, 38.0, 3.9)))
        assertTrue(NearestFuel(station("Argos", 90.0, 1.9), 1_900.0, 90.0).isNearerThan(next(far, 0.9, 4.9)))
        // By road it could be just as far
        assertFalse(near.isNearerThan(next(far, 5.5, 0.5)))
        assertTrue(near.isNearerThan(next(far, 5.5, 0.5), shown = true), "once shown it stays, no flicker")
        assertFalse(near.isNearerThan(next(far, 5.0, 0.5), shown = true))
        // None ahead on the track, or not known yet
        assertTrue(near.isNearerThan(null))
        // Off the track the way back to it counts
        assertTrue(near.isNearerThan(next(far, 5.5, 0.5), toTrackM = 3_000.0))
    }

    @Test
    fun `never the station that is next on the track anyway`() {
        val s = station("OMV", 90.0, 2.0)
        val area = destination(GeoPoint(s.lat, s.lon), 0.0, 40.0).let { FuelStation(it.lat, it.lon, "OMV") }
        assertFalse(NearestFuel(area, 2_000.0, 90.0).isNearerThan(next(s, 30.0, 0.1)), "a loop of the track leads there late")
    }

    @Test
    fun `range against the road, longer than the straight line`() {
        val n = NearestFuel(FuelStation(46.0, 14.5, null), 10_000.0, 0.0) // in the mountains up to about 25 km by road
        assertEquals(FuelLevel.SHORT, n.level(24.0))
        assertEquals(FuelLevel.TIGHT, n.level(26.0))
        assertEquals(FuelLevel.TIGHT, n.level(50.0), "was green with a detour of 1.4")
        assertEquals(FuelLevel.OK, n.level(56.0))
        assertNull(n.level(Double.NaN))
    }
}
