package app.northstar.core.gpx

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackCleanerTest {
    private val start = GeoPoint(46.3055, 13.4171)
    private fun pts(list: List<GeoPoint>, stepMs: Long = 1000L) = list.mapIndexed { i, p -> TrackCleaner.Point(p, i * stepMs) }
    /** A winding forest road at [mps], one point a second. */
    private fun ride(n: Int, mps: Double): MutableList<GeoPoint> {
        val out = mutableListOf(start)
        for (i in 1 until n) out += destination(out.last(), 90.0 + 40 * kotlin.math.sin(i / 6.0), mps)
        return out
    }

    @Test
    fun `single jumps of 50 to 100 m go, the rest stays`() {
        val r = ride(200, 8.0)
        val bad = listOf(30 to 50.0, 75 to 100.0, 120 to 70.0)
        for ((i, d) in bad) r[i] = destination(r[i], 200.0, d)
        assertEquals((0 until 200) - bad.map { it.first }.toSet(), TrackCleaner.keep(pts(r)))
    }

    @Test
    fun `a few wrong points in a row go together`() {
        val r = ride(100, 6.0)
        for (i in 40..43) r[i] = destination(r[i], 0.0, 90.0)
        assertEquals((0 until 100) - (40..43).toSet(), TrackCleaner.keep(pts(r)))
    }

    @Test
    fun `a wrong first or last point goes`() {
        val r = ride(60, 8.0)
        r[0] = destination(r[0], 180.0, 80.0); r[59] = destination(r[59], 0.0, 100.0)
        assertEquals((1 until 59).toList(), TrackCleaner.keep(pts(r)))
    }

    @Test
    fun `clean rides stay complete - slow, fast, sprint, hairpins, noise, gaps`() {
        val rnd = Random(1)
        for (mps in listOf(1.5, 8.0, 25.0, 45.0)) assertEquals(300, TrackCleaner.keep(pts(ride(300, mps))).size, "$mps m/s")
        // Noise of a few meters
        assertEquals(300, TrackCleaner.keep(pts(ride(300, 7.0).map { destination(it, rnd.nextDouble(360.0), rnd.nextDouble(8.0)) })).size)
        // From walking pace to 45 m/s at 5 m/s², and back
        val speeds = (0..9).map { 1.0 + it * 5 } + List(20) { 45.0 } + (9 downTo 0).map { 1.0 + it * 5 }
        var p = start
        assertEquals(speeds.size + 1, TrackCleaner.keep(pts(listOf(start) + speeds.map { v -> destination(p, 45.0, v).also { p = it } })).size)
        // Hairpins every 60 m
        p = start
        assertEquals(200, TrackCleaner.keep(pts(List(200) { i -> p.also { p = destination(p, if (i / 8 % 2 == 0) 80.0 else 260.0, 8.0) } })).size)
        // 40 s in a tunnel, then on
        val tunnel = ride(100, 20.0).mapIndexed { i, q -> TrackCleaner.Point(q, i * 1000L) }.filterIndexed { i, _ -> i !in 40..80 }
        assertEquals(tunnel.size, TrackCleaner.keep(tunnel).size)
    }

    @Test
    fun `a jump that doesn't come back is kept`() {
        val a = ride(50, 5.0)
        val b = ride(50, 5.0).map { destination(it, 0.0, 5_000.0) }
        assertEquals(100, TrackCleaner.keep(pts(a + b)).size)
    }

    @Test
    fun `a recording keeps its segments, heights and times`() {
        val r = ride(40, 8.0); r[10] = destination(r[10], 200.0, 80.0)
        val t0 = 1_764_770_000_000L
        val lines = r.mapIndexed { i, p -> GpxRecording.point(p.lat, p.lon, 500.0 + i, t0 + i * 1000L) }
        val raw = GpxRecording.header("R") + lines.take(20).joinToString("") + GpxRecording.SEGMENT_BREAK +
            "<trkpt lat=\"46.1.2\" lon=\"14.0\"><time>x</time></trkpt>\n" + lines.drop(20).joinToString("") + GpxRecording.FOOTER
        val c = assertNotNull(TrackCleaner.clean(raw.lineSequence(), "R & cleaned"))
        assertEquals(1, c.removed)
        assertEquals(listOf(19, 20), GpxRecording.readSegments(c.gpx.lineSequence()).map { it.size })
        assertTrue(lines[11] in c.gpx && lines[10] !in c.gpx)
        assertEquals("R & cleaned", GpxParser.parse(c.gpx.byteInputStream()).name)
        assertNull(TrackCleaner.clean(sequenceOf(GpxRecording.header("R"), GpxRecording.FOOTER), "R"))
        assertNull(TrackCleaner.clean(sequenceOf("rubbish", "<trkpt lat=\"46\" lon=\"14\"><time>never</time></trkpt>"), "R"))
    }
}
