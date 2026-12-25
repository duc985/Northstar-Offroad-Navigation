package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecordingStatsTest {
    /** One degree of latitude in meters (as distanceMeters counts it). */
    private val degree = app.northstar.core.distanceMeters(app.northstar.core.GeoPoint(30.0, -40.0), app.northstar.core.GeoPoint(31.0, -40.0))

    /** A point [m] meters north of the start, [s] seconds after it. */
    private fun point(m: Double, s: Int, eleM: Double? = 100.0, lon: Double = -40.0) = GpxRecording.point(30.0 + m / degree, lon, eleM, s * 1000L)

    private fun read(body: String) = RecordingStats.read((GpxRecording.header("Test") + body + GpxRecording.FOOTER).lineSequence())

    @Test
    fun `a steady ride`() {
        // 20 m/s for 100 s, climbing 1 m per 10 m
        val s = read((0..100).joinToString("") { point(it * 20.0, it, 100 + it * 2.0) })
        assertEquals(2000.0, s.lengthM, 1.0)
        assertEquals(0L, s.startMs)
        assertEquals(100_000L, s.endMs)
        assertEquals(100_000L, s.movingMs)
        assertEquals(0L, s.breakMs)
        assertEquals(20.0, assertNotNull(s.averageSpeedMps), 0.1)
        assertEquals(20.0, assertNotNull(s.topSpeedMps), 0.1)
        assertEquals(200.0, assertNotNull(s.upM), 15.0)
        assertEquals(0.0, assertNotNull(s.downM), 0.1)
        assertTrue(s.profile.size in 3..RecordingStats.PROFILE_VALUES)
    }

    @Test
    fun `stops and pauses are breaks, not riding time`() {
        val first = (0..50).joinToString("") { point(it * 10.0, it) }
        // 10 min standing (no points), then on; paused, and on 5 km farther an hour later
        val second = (0..50).joinToString("") { point(506.0 + it * 10, 650 + it) }
        val third = (0..50).joinToString("") { point(6000.0 + it * 10, 4300 + it, 900.0) }
        val s = read(first + second + GpxRecording.SEGMENT_BREAK + third)
        assertEquals(1506.0, s.lengthM, 1.0)
        assertEquals(150_000L, s.movingMs)
        assertEquals(4_350_000L, s.totalMs)
        assertEquals(4_200_000L, s.breakMs)
        assertEquals(10.0, assertNotNull(s.averageSpeedMps), 0.1)
        assertEquals(10.0, assertNotNull(s.topSpeedMps), 0.2)
        assertEquals(0.0, assertNotNull(s.upM), 0.1, "the height gained while paused doesn't count")
        assertEquals(900.0, assertNotNull(s.maxM), 0.1)
    }

    @Test
    fun `the top speed is a sprint, not a GPS jump`() {
        var m = 0.0
        val body = (0..120).joinToString("") { s ->
            m += if (s in 60..75) 30.0 else 10.0
            point(m, s, lon = if (s == 20) -40.0015 else -40.0) // 145 m beside the way for one second
        }
        assertEquals(30.0, assertNotNull(read(body).topSpeedMps), 0.5)
    }

    @Test
    fun `without points, heights or with damaged lines there are just fewer figures`() {
        val wpt = RecordedWaypoints.line(30.0, -40.0, null, 0, "WP", "x")
        val only = RecordingStats.read((GpxRecording.header("Test", listOf(wpt.trimEnd())) + GpxRecording.FOOTER).lineSequence())
        assertEquals(1, only.waypoints)
        assertEquals(0.0, only.lengthM)
        assertNull(only.startMs); assertNull(only.averageSpeedMps); assertNull(only.topSpeedMps); assertNull(only.upM)

        val s = read(point(0.0, 0, null) + "<trkpt lat=\"4.1.2\" lon=\"999\"><time>never</time></trkpt>\n" + point(10.0, 1, null))
        assertEquals(10.0, s.lengthM, 0.1)
        assertNull(s.upM); assertNull(s.maxM); assertNull(s.topSpeedMps)
        assertTrue(s.profile.isEmpty())
        // A clock set back while riding: no negative times
        assertEquals(0L, read(point(0.0, 100) + point(10.0, 50)).totalMs)
    }

    @Test
    fun `the name is read back as it was given`() {
        val name = "Süd <Alps> & \"more\" &lt;"
        assertEquals(name, GpxRecording.readName(GpxRecording.header(name).lineSequence()))
        assertEquals(name, GpxRecording.readName(GpxRename.rename(GpxRecording.header("Old") + point(0.0, 0) + GpxRecording.FOOTER, name).lineSequence()))
        assertNull(GpxRecording.readName(sequenceOf("<gpx>", "<trk>")))
    }
}
