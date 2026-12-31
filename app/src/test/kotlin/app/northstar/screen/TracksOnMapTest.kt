package app.northstar.screen

import app.northstar.gpx.GpxRepository
import app.northstar.testing.FakeContext
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When the GPX button of the dock is filled with the accent color. */
class TracksOnMapTest {
    @TempDir lateinit var tmp: File

    private fun twoDays() = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
<trk><name>Day 1</name><trkseg><trkpt lat="46.0" lon="14.0"/><trkpt lat="46.01" lon="14.0"/></trkseg></trk>
<trk><name>Day 2</name><trkseg><trkpt lat="46.01" lon="14.0"/><trkpt lat="46.02" lon="14.0"/></trkseg></trk></gpx>"""

    @Test
    fun `a track counts as on the map while it is visible, followed or left for fuel`() = runTest {
        val c = TrackController(GpxRepository(FakeContext(tmp)))
        assertFalse(c.anyOnMap(null), "no files")
        c.add(File(tmp, "POIs.gpx").apply { writeText("<gpx version=\"1.1\"><wpt lat=\"46.0\" lon=\"14.0\"><name>Camp</name></wpt></gpx>") })
        assertEquals(1, c.entries.single().gpx.waypoints.size)
        assertFalse(c.anyOnMap(null), "POIs are no tracks")

        c.add(File(tmp, "ACT.gpx").apply { writeText(twoDays()) })
        val both = listOf("ACT.gpx#0", "ACT.gpx#1")
        assertTrue(c.anyOnMap(null))
        c.setVisible(both.take(1), false)
        assertTrue(c.anyOnMap(null), "the second one is still visible")
        c.setVisible(both, false)
        assertFalse(c.anyOnMap(null), "all hidden")

        c.follow("ACT.gpx#0")
        assertTrue(c.anyOnMap(null), "followed, although hidden")
        c.follow(null)
        assertFalse(c.anyOnMap(null), "no longer followed")
        assertTrue(c.anyOnMap("ACT.gpx#1"), "left for a fuel station")
        assertFalse(c.anyOnMap("Gone.gpx#0"), "a deleted one is not on the map")

        c.setVisible(both, true); c.follow("ACT.gpx#0")
        c.delete(c.entries.first { it.file.name == "ACT.gpx" })
        assertFalse(c.anyOnMap(null), "deleted")
    }
}
