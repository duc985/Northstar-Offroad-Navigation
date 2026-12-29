package app.northstar.core.gpx

import app.northstar.core.GeoPoint
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RecordedWaypointsTest {
    @TempDir lateinit var tmp: File

    private fun recording() = File(tmp, "Ride.gpx").apply {
        writeText(GpxRecording.header("Ride") + (0 until 4).joinToString("") { GpxRecording.point(46.0 + it * 0.0002, 14.0, 300.0, 1000L * it) })
    }

    private fun parse(f: File) = f.inputStream().use { GpxParser.parse(it, "x") }

    @Test
    fun `waypoints end up before the track, with name, description and height`() {
        val f = recording()
        val side = RecordedWaypoints.fileFor(f)
        side.appendText(RecordedWaypoints.line(46.0001, 14.0, 512.3, 1_764_770_000_000L, "WP <1> &\n2", "Marked now"))
        side.appendText(RecordedWaypoints.line(46.0004, 14.0, null, 1_764_770_001_000L, "WP 2", "Marked later"))
        assertEquals(listOf(GeoPoint(46.0001, 14.0), GeoPoint(46.0004, 14.0)), side.useLines { RecordedWaypoints.positions(it) })
        RecordedWaypoints.finish(f)

        val gpx = parse(f)
        assertEquals("Ride", gpx.name)
        assertEquals(4, gpx.tracks.single().points.size)
        assertEquals(listOf("WP <1> & 2", "WP 2"), gpx.waypoints.map { it.name })
        assertEquals("Marked now", gpx.waypoints[0].description)
        val text = f.readText()
        assertTrue(text.indexOf("<wpt") < text.indexOf("<trk>"))
        assertTrue(GpxRecording.isFinished(text))
        assertEquals(listOf(f), tmp.listFiles()!!.toList(), "nothing left beside the recording")
    }

    @Test
    fun `without waypoints the recording just gets its footer`() {
        val f = recording()
        val before = f.readText()
        RecordedWaypoints.finish(f)
        assertEquals(before + GpxRecording.FOOTER, f.readText())
    }

    @Test
    fun `half a line and impossible positions are left out`() {
        val f = recording()
        val good = RecordedWaypoints.line(46.0, 14.0, null, 0L, "WP", "ok")
        RecordedWaypoints.fileFor(f).writeText(good + "<wpt lat=\"95.0\" lon=\"14.0\"></wpt>\n<wpt lat=\"46.1.2\" lon=\"14.0\"></wpt>\n" + good.take(60))
        RecordedWaypoints.finish(f)
        assertEquals(1, parse(f).waypoints.size)
        assertFalse(RecordedWaypoints.isWaypoint(good.trimEnd().dropLast(1)))
    }

    @Test
    fun `a file that can't be rewritten gets the waypoints after the track`() {
        val f = recording()
        File(tmp, "Ride.gpx.tmp").mkdir() // no temporary file possible
        RecordedWaypoints.fileFor(f).writeText(RecordedWaypoints.line(46.0, 14.0, null, 0L, "WP", "ok"))
        RecordedWaypoints.finish(f)
        val gpx = parse(f)
        assertEquals(4, gpx.tracks.single().points.size)
        assertEquals("WP", gpx.waypoints.single().name)
    }

    @Test
    fun `the cleaned copy keeps the waypoints`() {
        val f = recording()
        RecordedWaypoints.fileFor(f).writeText(RecordedWaypoints.line(46.0, 14.0, null, 0L, "WP", "ok"))
        RecordedWaypoints.finish(f)
        val clean = assertNotNull(f.useLines { TrackCleaner.clean(it, "Ride (cleaned)") })
        val gpx = GpxParser.parse(clean.gpx.byteInputStream())
        assertEquals("WP", gpx.waypoints.single().name)
        assertEquals(4, gpx.tracks.single().points.size)
        assertEquals(0, clean.removed)
    }
}
