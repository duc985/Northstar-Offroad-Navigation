package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoadBlockTest {
    // Made up, straight north in the Atlantic: about 3.3 km
    private val track = Track("t", List(31) { TrackPoint(10.0 + it * 0.001, -30.0) })
    private val here = GeoPoint(10.01, -30.0)
    private val along = track.cumulativeMeters[10]

    @Test
    fun `begins ahead of the rider and is as long as asked for, both ways`() {
        for (reversed in listOf(false, true)) {
            val b = RoadBlock.ahead(track, along, reversed, 500.0, here)
            assertEquals(50.0, distanceMeters(here, b.first()), 1.0)
            assertEquals(530.0, distanceMeters(here, b.last()), 1.0)
            assertTrue(b.all { (it.lat < here.lat) == reversed })
            assertTrue(b.zipWithNext().all { (p, q) -> distanceMeters(p, q) < 2 * RoadBlock.RADIUS_M }, "no gap to slip through")
        }
    }

    @Test
    fun `the end of the way stays free`() {
        val b = RoadBlock.ahead(track, track.lengthMeters - 300, false, 2000.0, GeoPoint(10.0273, -30.0))
        assertTrue(b.isNotEmpty() && b.all { distanceMeters(it, track.points.last().toGeoPoint()) >= 30 })
        assertEquals(emptyList(), RoadBlock.ahead(track, track.lengthMeters - 40, false, 100.0, GeoPoint(10.0296, -30.0)))
    }

    @Test
    fun `joined again behind it, or not at all`() {
        assertEquals(along + 610, RoadBlock.rejoinM(track, along, false, 500.0)!!, 1e-6)
        assertEquals(along - 610, RoadBlock.rejoinM(track, along, true, 500.0)!!, 1e-6)
        assertNull(RoadBlock.rejoinM(track, along, true, 2000.0))
        assertNull(RoadBlock.rejoinM(track, track.lengthMeters - 200, false, 500.0))
    }

    @Test
    fun `tells a route through it from one beside it`() {
        val b = RoadBlock.ahead(track, along, false, 100.0, here)
        assertTrue(RoadBlock.isOn(track.points, b))
        assertTrue(RoadBlock.isOn(listOf(TrackPoint(10.0, -30.0), TrackPoint(10.03, -30.0)), b), "long lines between few points too")
        assertFalse(RoadBlock.isOn(track.points.map { TrackPoint(it.lat, it.lon + 0.0003) }, b))
        assertFalse(RoadBlock.isOn(track.points, emptyList()))
    }

    @Test
    fun `the destination stays free, also when it is not at the end of the way`() {
        val hotel = GeoPoint(10.013, -29.9999)
        val b = RoadBlock.ahead(track, along, false, 500.0, here, hotel)
        assertTrue(b.isNotEmpty() && b.all { distanceMeters(it, hotel) >= 30 })
        assertTrue(b.size < RoadBlock.ahead(track, along, false, 500.0, here).size)
    }

    @Test
    fun `ridden through is more than standing at the barrier or crossing the road`() {
        val b = RoadBlock.ahead(track, along, false, 500.0, here)
        fun ride(vararg at: GeoPoint, blocked: List<GeoPoint> = b) = RoadBlock.Ridden(blocked).also { r -> at.forEach(r::update) }.through
        assertFalse(ride(here, b[0], b[0], b[1], b[0], here))
        assertFalse(ride(GeoPoint(b[5].lat, -30.001), b[5], GeoPoint(b[5].lat, -29.999)))
        assertTrue(ride(b[0], b[1], b[2])); assertTrue(ride(b[4], b[2]), "from the other side")
        val far = b.map { GeoPoint(it.lat + 0.1, it.lon) }
        assertFalse(ride(b[0], far[0], blocked = b + far), "the beginnings of two closed roads")
        assertFalse(ride(here, blocked = emptyList()))
    }

    @Test
    fun `rolled up to the barrier only the circles around the rider go, after a restart in the middle all of them`() {
        val b = RoadBlock.ahead(track, along, false, 500.0, here)
        assertEquals(b, RoadBlock.clearOf(b, here))
        assertTrue(RoadBlock.clearOf(b, b[0]).let { it.size in b.size - 2..b.size - 1 && b.drop(2).all(it::contains) })
        for (at in listOf(here, b[0], b[1], b.last())) assertEquals(b, RoadBlock.afterRestart(b, at))
        assertEquals(emptyList(), RoadBlock.afterRestart(b, b[3]))
    }

    @Test
    fun `saved and read again, damaged text is no error`() {
        val b = RoadBlock.ahead(track, along, false, 100.0, here)
        val back = RoadBlock.read(RoadBlock.write(b))
        assertEquals(b.size, back.size)
        assertTrue(b.zip(back).all { (p, q) -> distanceMeters(p, q) < 0.2 })
        assertEquals(emptyList(), RoadBlock.read(null))
        assertEquals(listOf(GeoPoint(1.0, 2.0)), RoadBlock.read("x;1,2;NaN,3;91,0;;5"))
    }

    @Test
    fun `BRouter gets longitude first`() {
        assertNull(RoadBlock.nogos(emptyList()))
        assertEquals("-30.000000,10.000000,20|5.500000,51.000000,20", RoadBlock.nogos(listOf(GeoPoint(10.0, -30.0), GeoPoint(51.0, 5.5))))
    }
}
