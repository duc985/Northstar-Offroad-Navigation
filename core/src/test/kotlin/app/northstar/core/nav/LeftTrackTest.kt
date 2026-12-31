package app.northstar.core.nav

import app.northstar.core.gpx.Track
import app.northstar.core.GeoPoint
import app.northstar.core.bearingDegrees
import app.northstar.core.destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Off a track to a fuel station: where the rider turned off, and where they can join it again. */
class LeftTrackTest {
    /** 10 km north, 4 km east, 10 km south: the last leg runs back beside the first. */
    private val track = buildTrack(0.0 to 10_000.0, 90.0 to 4_000.0, 180.0 to 10_000.0)
    private fun at(m: Double) = track.poseAt(m).let { GeoPoint(it.lat, it.lon) }

    /** One fix a second from [from] straight to [to]. */
    private fun LeftTrack.ride(from: GeoPoint, bearing: Double, meters: Double, speed: Double = 15.0): GeoPoint {
        var m = 0.0; var p = from
        while (m <= meters) { p = destination(from, bearing, m); update(p, speed, 5.0); m += speed }
        return p
    }

    @Test fun `the turn-off moves along until the rider leaves the track`() {
        val l = LeftTrack(track, false, 1_000.0)
        val fork = l.ride(at(1_000.0), 0.0, 3_000.0)
        assertEquals(4_000.0, l.alongM, 20.0)
        val station = l.ride(fork, 270.0, 2_000.0)
        assertEquals(4_000.0, l.alongM, 40.0)
        assertEquals(2_000.0, l.turnOff(station).distanceM, 60.0)
        assertNull(l.nearest(station), "the turn-off is the nearest point itself")
    }

    @Test fun `a station further on offers a shortcut and says what it skips`() {
        val l = LeftTrack(track, false, 4_000.0)
        // Beside the track, 2 km west of it and 3 km further north
        val station = l.ride(l.ride(at(4_000.0), 270.0, 2_000.0), 0.0, 3_000.0)
        val p = assertNotNull(l.nearest(station))
        assertEquals(7_000.0, p.alongM, 50.0)
        assertEquals(3_000.0, l.skippedM(p), 90.0)
        assertTrue(p.distanceM < l.turnOff(station).distanceM)
    }

    @Test fun `reversed, ahead is towards the start of the file`() {
        val l = LeftTrack(track, true, 7_000.0)
        val station = l.ride(l.ride(at(7_000.0), 270.0, 2_000.0), 180.0, 3_000.0)
        val p = assertNotNull(l.nearest(station))
        assertEquals(4_000.0, p.alongM, 50.0)
        assertEquals(3_000.0, l.skippedM(p), 90.0)
        // The nearest point is on the part ridden already
        val behind = LeftTrack(track, true, 4_000.0)
        val north = behind.ride(behind.ride(at(4_000.0), 270.0, 2_000.0), 0.0, 3_000.0)
        val back = assertNotNull(behind.nearest(north))
        assertEquals(7_000.0, back.alongM, 50.0)
        assertEquals(-3_000.0, behind.skippedM(back), 90.0)
    }

    @Test fun `a nearest point a little before the turn-off is offered and says what is ridden again`() {
        // Distances as on a real ride: the track bends away from the station 280 m before the turn-off, which is 110 m further
        val bend = buildTrack(0.0 to 7_490.0, 19.0 to 3_240.0)
        fun on(m: Double) = bend.poseAt(m).let { GeoPoint(it.lat, it.lon) }
        val l = LeftTrack(bend, false, 7_770.0)
        val station = destination(on(7_490.0), 270.0, 1_740.0)
        val p = assertNotNull(l.nearest(station))
        assertEquals(1_740.0, p.distanceM, 10.0)
        assertEquals(1_850.0, l.turnOff(station).distanceM, 15.0)
        assertEquals(-280.0, l.skippedM(p), 30.0)
        // Only 20 m nearer is not worth 280 m ridden again
        assertNull(LeftTrack(track, false, 5_000.0).nearest(destination(at(4_720.0), 270.0, 1_740.0)))
    }

    @Test fun `on a way there and back the part still to come wins`() {
        val spur = buildTrack(90.0 to 6_000.0, 270.0 to 6_000.0, 0.0 to 1_000.0)
        // Turned off at 5 km on the way there; the road beside 2 km comes again at 10 km
        val l = LeftTrack(spur, false, 5_000.0)
        val p = assertNotNull(l.nearest(destination(spur.poseAt(2_000.0).let { GeoPoint(it.lat, it.lon) }, 180.0, 800.0)))
        assertEquals(10_000.0, p.alongM, 50.0)
    }

    @Test fun `the nearest point comes first unless it costs much of the track`() {
        assertTrue(LeftTrack.nearestFirst(-280.0) && LeftTrack.nearestFirst(10_000.0))
        assertTrue(!LeftTrack.nearestFirst(10_100.0) && !LeftTrack.nearestFirst(-28_000.0))
    }

    @Test fun `crossing another part of the track is not being there`() {
        val l = LeftTrack(track, false, 2_000.0)
        // Straight across to the last leg, 20 km further along the track, and beyond
        l.ride(at(2_000.0), 90.0, 6_000.0)
        assertEquals(2_000.0, l.alongM, 60.0)
    }

    @Test fun `standing for long and bad positions change nothing`() {
        val l = LeftTrack(track, false, 2_000.0)
        val station = l.ride(at(2_000.0), 270.0, 500.0)
        repeat(3_600) { l.update(destination(station, it * 137.0 % 360, 8.0), 0.3, 8.0) }
        l.update(at(2_900.0), 15.0, 400.0)
        assertEquals(2_000.0, l.alongM, 40.0)
        // An hour of wandering must not have opened the way to a far part of the track
        l.update(at(3_500.0), 15.0, 5.0)
        assertTrue(l.alongM < 3_550.0)
        l.update(at(20_000.0), 0.0, 5.0)
        assertTrue(l.alongM < 3_550.0)
    }

    @Test fun `continued after a restart, riding back onto the track counts again`() {
        val l = LeftTrack(track, false, 2_000.0)
        val station = destination(at(5_000.0), 270.0, 1_000.0)
        l.update(station, 0.0, 5.0)
        assertEquals(2_000.0, l.alongM, 1.0)
        l.ride(station, 90.0, 1_000.0)
        assertEquals(5_000.0, l.alongM, 40.0)
    }

    @Test fun `followed again, the match starts on the right leg of a way there and back`() {
        // 3 km out and back on the same road, then 1 km on
        val spur = buildTrack(90.0 to 3_000.0, 270.0 to 3_000.0, 0.0 to 1_000.0)
        val p = spur.poseAt(5_000.0) // on the way back; the way there is at 1000 m
        fun first(resumeAtM: Double?) = NavigationEngine().apply { setTrack(NavigationEngine.prepareTrack(spur, false, emptyList(), resumeAtM)) }
            .update(GpsFix(p.lat, p.lon, 0.0, null, 5.0, 0)).match!!.alongM
        assertEquals(1_000.0, first(null), 20.0)
        assertEquals(5_000.0, first(5_000.0), 20.0)
    }

    @Test fun `a changed file goes on where the ride is, not where the track was joined`() {
        val spur = buildTrack(90.0 to 3_000.0, 270.0 to 3_000.0, 0.0 to 1_000.0)
        val e = NavigationEngine().apply { setTrack(NavigationEngine.prepareTrack(spur, false, emptyList(), 1_000.0)) }
        fun at(m: Double, t: Long) = spur.poseAt(m).let { e.update(GpsFix(it.lat, it.lon, 0.0, null, 5.0, t)).match!!.alongM }
        var t = 0L
        for (m in 1_000..5_000 step 50) at(m.toDouble(), t++ * 3_000)
        assertEquals(5_000.0, at(5_000.0, t++ * 3_000), 20.0)
        // Renamed: read again, with the place of the way back still remembered
        val renamed = Track("new", spur.points)
        e.setTrack(NavigationEngine.prepareTrack(renamed, false, emptyList(), 1_000.0))
        assertEquals(5_000.0, at(5_000.0, t * 3_000), 20.0)
    }

    @Test fun `followed again on the last part of a loop, it still ends by itself`() {
        val loop = buildTrack(0.0 to 1_000.0, 90.0 to 1_000.0, 180.0 to 1_000.0, 270.0 to 1_000.0)
        fun finishes(resumeAtM: Double?): Boolean {
            val e = NavigationEngine().apply { setTrack(NavigationEngine.prepareTrack(loop, false, emptyList(), resumeAtM)) }
            var t = 0L; var m = 3_000.0; var done = false
            while (m <= 4_000.0) {
                val a = loop.poseAt(m); val b = loop.poseAt(m + 5)
                val course = if (m < 3_990) bearingDegrees(GeoPoint(a.lat, a.lon), GeoPoint(b.lat, b.lon)) else 270.0
                done = e.update(GpsFix(a.lat, a.lon, 10.0, course, 5.0, t)).finished != null || done
                t += 1000; m += 10
            }
            return done
        }
        assertTrue(finishes(3_000.0))
        assertTrue(!finishes(null), "without it, less than half of the loop is ridden")
    }
}
