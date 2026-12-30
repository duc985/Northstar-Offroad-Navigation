package app.northstar.screen

import app.northstar.gpx.GpxRepository
import app.northstar.testing.FakeContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackControllerTest {
    @TempDir lateinit var tmp: File

    private fun twoDays() = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
<trk><name>Day 1</name><trkseg><trkpt lat="46.0" lon="14.0"/><trkpt lat="46.01" lon="14.0"/></trkseg></trk>
<trk><name>Day 2</name><trkseg><trkpt lat="46.01" lon="14.0"/><trkpt lat="46.02" lon="14.0"/></trkseg></trk></gpx>"""

    @Test
    fun `following, visibility, next stage and deleting`() = runTest {
        val ctx = FakeContext(tmp)
        val c = TrackController(GpxRepository(ctx))
        c.add(File(tmp, "ACT.gpx").apply { writeText(twoDays()) })
        assertEquals(listOf("ACT.gpx"), c.entries.map { it.file.name })

        c.follow("ACT.gpx#0")
        assertEquals("Day 1", c.activeTrack?.name)
        assertEquals("ACT.gpx#1", c.nextStage?.first)
        c.follow("ACT.gpx#1", reversed = true)
        assertEquals("ACT.gpx#0", c.nextStage?.first, "reversed: the stage before")
        c.follow("ACT.gpx#0", reversed = true)
        assertNull(c.nextStage)

        // Kept for the next start
        val again = TrackController(GpxRepository(ctx))
        assertEquals("ACT.gpx#0", again.activeKey); assertTrue(again.activeReversed)

        c.setVisible(listOf("ACT.gpx#0", "ACT.gpx#1"), false)
        assertEquals(setOf("ACT.gpx#0", "ACT.gpx#1"), c.hidden)
        c.setVisible(listOf("ACT.gpx#1"), true)
        assertEquals(setOf("ACT.gpx#0"), c.hidden)

        c.setColor("ACT.gpx#0", -5); c.setColor("ACT.gpx#1", -6); c.setColor("ACT.gpx#1", 0)
        assertEquals(mapOf("ACT.gpx#0" to -5), c.colors, "0 = automatic again")
        assertEquals(c.colors, TrackController(GpxRepository(ctx)).colors, "kept for the next start")

        val fp = app.northstar.core.ridelog.RideLogFormat.fingerprint(c.entries.single().gpx.tracks[1])
        assertEquals("ACT.gpx#1", c.keyOf(fp))
        assertNull(c.keyOf("nothing"))

        c.delete(c.entries.single())
        assertTrue(c.entries.isEmpty()); assertNull(c.activeKey); assertTrue(c.hidden.isEmpty()); assertTrue(c.colors.isEmpty())
        assertNull(c.activeTrack)
    }

    @Test
    fun `a waypoint saved into another file keeps the followed track, a changed file doesn't`() = runTest {
        val ctx = FakeContext(tmp)
        val c = TrackController(GpxRepository(ctx))
        c.add(File(tmp, "ACT.gpx").apply { writeText(twoDays()) })
        c.follow("ACT.gpx#0")
        val track = c.activeTrack
        c.add(File(tmp, "My POIs.gpx").apply { writeText("""<gpx version="1.1"><wpt lat="46" lon="14"><name>WP</name></wpt></gpx>""") })
        assertEquals(2, c.entries.size)
        assertTrue(track === c.activeTrack, "still the same object: map data and progress stay")

        c.entries.first { it.file.name == "ACT.gpx" }.file.writeText(twoDays().replace("lat=\"46.01\" lon=\"14.0\"/></trkseg></trk>\n<trk>", "lat=\"46.015\" lon=\"14.0\"/></trkseg></trk>\n<trk>"))
        c.reload()
        assertTrue(track !== c.activeTrack); assertEquals(46.015, c.activeTrack!!.points.last().lat)
    }

    @Test
    fun `a finished track is no longer followed and the next stage stays on offer`() = runTest {
        val ctx = FakeContext(tmp)
        val c = TrackController(GpxRepository(ctx))
        c.add(File(tmp, "ACT.gpx").apply { writeText(twoDays()) })
        c.follow("ACT.gpx#0")
        c.finish()
        assertNull(c.activeKey); assertNull(TrackController(GpxRepository(ctx)).activeKey, "also after a restart")
        assertEquals("ACT.gpx#1", c.stageAfter?.key); assertEquals("Day 2", c.stageAfter?.name)
        c.follow("ACT.gpx#1")
        assertNull(c.stageAfter)
        c.finish()
        assertNull(c.activeKey); assertNull(c.stageAfter, "the last stage")
    }

    @Test
    fun `a track deleted while the files are read stays deleted`() = kotlinx.coroutines.runBlocking {
        fun big(n: Int) = "<gpx version=\"1.1\"><trk><name>T$n</name><trkseg>" +
            (0 until 3000).joinToString("") { "<trkpt lat=\"${46 + it * 0.0001}\" lon=\"14.0\"/>" } + "</trkseg></trk></gpx>"
        repeat(10) { round ->
            val c = TrackController(GpxRepository(FakeContext(File(tmp, "$round").apply { mkdirs() })))
            repeat(3) { n -> c.add(File(tmp, "f$n.gpx").apply { writeText(big(n)) }) }
            val gone = c.entries.first()
            // Another file is imported at the same time. On the same thread as the deletion, like the main thread in the app: only reading runs beside it
            val import = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { c.add(File(tmp, "new.gpx").apply { writeText(big(9)) }) }
            kotlinx.coroutines.delay(1L + round % 5)
            c.delete(gone); import.join()
            assertEquals(setOf("f1.gpx", "f2.gpx", "new.gpx"), c.entries.map { it.file.name }.toSet())
        }
    }
}
