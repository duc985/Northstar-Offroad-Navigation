package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.gpx.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Following ends by itself once the track is ridden and its last point passed – and never before. */
class TrackFinishTest {
    private val line = buildTrack(0.0 to 2000.0)
    /** 1 km square: ends where it starts. */
    private val loop = buildTrack(0.0 to 250.0, 90.0 to 250.0, 180.0 to 250.0, 270.0 to 250.0, step = 10.0)

    private class Rider(val track: Track, val reversed: Boolean = false, val offsetM: Double = 4.0, val hz: Int = 1) {
        val e = NavigationEngine().apply { setTrack(track, reversed, emptyList()) }
        var t = 0L
        var last: NavState? = null

        fun at(p: GeoPoint, speed: Double, course: Double?): Boolean {
            last = e.update(GpsFix(p.lat, p.lon, speed, course, 5.0, t)); t += 1000L / hz
            return last!!.finished != null
        }

        /** Rides along the track (meters in travel direction); returns where it was finished. */
        fun ride(fromM: Double, toM: Double, speed: Double = 12.0): Double? {
            var m = fromM
            while (m <= toM) {
                val along = if (reversed) track.lengthMeters - m else m
                val p = track.poseAt(along); val q = track.poseAt(along + if (reversed) -5.0 else 5.0)
                val course = if (p.lat == q.lat && p.lon == q.lon) null else app.northstar.core.bearingDegrees(GeoPoint(p.lat, p.lon), GeoPoint(q.lat, q.lon))
                if (at(destination(GeoPoint(p.lat, p.lon), 90.0, offsetM), speed, course)) return m
                m += speed / hz
            }
            return null
        }
    }

    private val end = line.poseAt(2000.0).let { GeoPoint(it.lat, it.lon) }

    @Test fun `ridden to the end and past it`() {
        for (hz in listOf(1, 10)) {
            val r = Rider(line, hz = hz)
            assertNull(r.ride(0.0, 1990.0))
            assertTrue((1..5 * hz).any { r.at(destination(end, 0.0, 12.0 * it / hz), 12.0, 0.0) }, "$hz Hz")
            assertSame(line, r.last!!.finished!!.track)
            // It stays so until another track is followed
            assertTrue(r.at(destination(end, 0.0, 300.0), 12.0, 0.0))
            r.e.setTrack(line, true, emptyList())
            assertTrue(!r.at(destination(end, 0.0, 10.0), 12.0, 180.0))
        }
    }

    @Test fun `reversed it ends at the track's start`() {
        val r = Rider(line, reversed = true)
        assertNull(r.ride(0.0, 1960.0))
        assertNotNull(r.ride(1970.0, 2000.0, speed = 5.0))
        assertTrue(r.last!!.finished!!.reversed)
    }

    @Test fun `joined halfway`() { assertNotNull(Rider(line).ride(1500.0, 2000.0, speed = 5.0)) }

    @Test fun `parked just before the last point`() {
        val r = Rider(line)
        assertNull(r.ride(0.0, 1980.0))
        val p = line.poseAt(1980.0).let { GeoPoint(it.lat, it.lon) }
        assertEquals(11, (1..30).first { r.at(p, 0.0, null) })
    }

    @Test fun `turned off just before the last point`() {
        val r = Rider(line)
        assertNull(r.ride(0.0, 1985.0))
        val p = line.poseAt(1985.0).let { GeoPoint(it.lat, it.lon) }
        assertTrue((1..10).any { r.at(destination(p, 90.0, it * 10.0), 10.0, 90.0) })
    }

    @Test fun `not at the start of a loop, but at its end`() {
        for (reversed in listOf(false, true)) {
            val r = Rider(loop, reversed)
            // Standing at the start first, GPS wandering
            val start = loop.poseAt(0.0).let { GeoPoint(it.lat, it.lon) }
            repeat(40) { assertTrue(!r.at(destination(start, it * 137.0 % 360, 6.0), 0.2, null)) }
            assertNull(r.ride(0.0, 960.0, speed = 8.0), "reversed $reversed")
            // Past the end, straight on
            val out = if (reversed) 180.0 else 270.0
            assertTrue((-2..4).any { r.at(destination(start, out, it * 11.0), 11.0, out) }, "reversed $reversed")
        }
    }

    @Test fun `riding to a loop's start along its last stretch does not end it`() {
        assertNull(Rider(loop).ride(700.0, 1000.0, speed = 8.0))
    }

    @Test fun `there and back on the same way ends only after the way back`() {
        val there = buildTrack(0.0 to 1000.0, 180.0 to 1000.0, step = 20.0)
        val r = Rider(there)
        assertNull(r.ride(0.0, 1960.0, speed = 10.0))
        assertNotNull(r.ride(1970.0, 2000.0, speed = 5.0))
    }

    @Test fun `crossing the end from the side is no ride`() {
        val r = Rider(line)
        for (d in -20..20) assertTrue(!r.at(destination(end, 90.0, d * 10.0), 10.0, 90.0))
    }
}
