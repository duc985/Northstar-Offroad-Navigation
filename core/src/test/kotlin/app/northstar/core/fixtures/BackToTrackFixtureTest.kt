package app.northstar.core.fixtures

import app.northstar.core.GeoPoint
import app.northstar.core.bearingDegrees
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.GpxRecording
import app.northstar.core.gpx.TrackCleaner
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NavigationEngine
import app.northstar.core.nav.TrackJoin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The recorded ride: "clean.gpx" without the two GPS jumps, and off the loop and back on it ("Back to track"). */
class BackToTrackFixtureTest {
    private val track = Fixtures.loop()
    private val raw = Fixtures.text("loop-ride.gpx")

    private fun points(gpx: String): List<GeoPoint> = GpxRecording.readPoints(gpx.lineSequence())

    /** Rides [points] at one fix a second. */
    private fun ride(points: List<GeoPoint>): List<NavState> {
        val engine = NavigationEngine().apply { setTrack(track, false, emptyList()) }
        return points.mapIndexed { i, p ->
            val from = points[maxOf(0, i - 1)]; val to = if (i == 0) points[1] else p
            engine.update(GpsFix(p.lat, p.lon, distanceMeters(from, to), bearingDegrees(from, to), 5.0, i * 1000L))
        }
    }

    @Test
    fun `cleaning takes out exactly the two jumps`() {
        val before = points(raw)
        val cleaned = assertNotNull(TrackCleaner.clean(raw.lineSequence(), "Fixture ride clean"))
        assertEquals(2, cleaned.removed)
        assertEquals(before.filterIndexed { i, _ -> i != 40 && i != 90 }, points(cleaned.gpx))
    }

    @Test
    fun `the jumps do not count as leaving the track, the detour does once`() {
        val states = ride(points(raw))
        val off = states.map { assertNotNull(it.match).offTrack }
        assertFalse(off.take(150).any { it }, "off track before the turn-off")
        assertEquals(2, off.zipWithNext().count { (a, b) -> a != b }, "off the track once and back once")
        assertTrue(off.indexOf(true) in 151..170, "warned after ${off.indexOf(true) - 150} s")
        assertFalse(off.last())
        assertEquals(2800.0, states.last().match!!.alongM, 30.0)
    }

    @Test
    fun `the way back leads to the nearest point of the track`() {
        val p = points(raw)[190] // 400 m south of the first leg
        val join = assertNotNull(TrackJoin.nearest(track, p.lat, p.lon))
        assertEquals(400.0, join.distanceM, 5.0)
        assertEquals(1500.0, join.alongM, 5.0)
        // The same point whichever way the track is ridden: only the start changes with the direction
        assertEquals(track.lengthMeters, TrackJoin.start(track, true, p.lat, p.lon)!!.alongM, 1e-6)
        // Halfway back the nearest point has moved on
        val later = points(raw)[215]
        assertTrue(TrackJoin.nearest(track, later.lat, later.lon)!!.alongM in 1550.0..1750.0)
    }
}
