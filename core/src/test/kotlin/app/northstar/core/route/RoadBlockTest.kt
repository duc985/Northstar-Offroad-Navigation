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
    fun `open again once the rider is in it`() {
        val b = RoadBlock.ahead(track, along, false, 500.0, here)
        assertEquals(b, RoadBlock.remaining(b, here))
        assertEquals(emptyList(), RoadBlock.remaining(b, b[3]))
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
