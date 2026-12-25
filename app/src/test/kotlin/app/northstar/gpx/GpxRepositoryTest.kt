package app.northstar.gpx

import app.northstar.core.gpx.GpxFile
import app.northstar.core.gpx.GpxPart
import app.northstar.testing.FakeContext
import app.northstar.testing.gpxXml
import app.northstar.testing.straightTrack
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GpxRepositoryTest {
    @TempDir lateinit var tmp: File

    @Test
    fun `own files are added, listed sorted and deleted with their settings`() {
        val repo = GpxRepository(FakeContext(tmp))
        val b = File(tmp, "b.gpx").apply { writeText(gpxXml("B")) }
        val a = File(tmp, "A.gpx").apply { writeText(gpxXml("A")) }
        repo.importFile(b); val entryA = repo.importFile(a)
        File(tmp, "files/gpx/broken.gpx").writeText("nope")
        assertEquals(listOf("A.gpx", "b.gpx"), repo.loadAll().map { it.file.name }, "sorted, unreadable skipped")

        repo.setHidden(setOf("A.gpx#0", "b.gpx#0"))
        repo.activeKey = "A.gpx#0"; repo.activeReversed = true
        repo.delete(entryA)
        assertEquals(setOf("b.gpx#0"), repo.hiddenKeys())
        assertNull(repo.activeKey)
        assertFalse(entryA.file.exists())
        assertTrue(repo.activeReversed)
    }

    @Test
    fun `chosen and automatic colors stay with their file`() {
        val ctx = FakeContext(tmp)
        val repo = GpxRepository(ctx)
        fun add(name: String) = repo.importFile(File(tmp, "$name.gpx").apply { writeText(gpxXml(name)) })
        fun slots() = GpxRepository(ctx).loadAll().associate { it.file.name to it.colorSlot }
        add("M"); add("N")
        assertEquals(mapOf("M.gpx" to 0, "N.gpx" to 1), slots())
        val a = add("A")
        assertEquals(mapOf("A.gpx" to 2, "M.gpx" to 0, "N.gpx" to 1), slots(), "a file before them changes nothing")

        repo.setChosenColors(mapOf("M.gpx#0" to -5, "A.gpx#0" to -7))
        repo.rename(repo.loadAll().first { it.file.name == "M.gpx" }, "Z")
        repo.delete(a)
        assertEquals(mapOf("Z.gpx#0" to -5), GpxRepository(ctx).chosenColors(), "moved with the name, gone with the file")
        assertEquals(mapOf("N.gpx" to 1, "Z.gpx" to 0), slots())
    }

    /** Two tracks and two POIs in one file, as ACT downloads have them. */
    private val mixed = """<gpx version="1.1" creator="t"><wpt lat="46.0" lon="14.0"><name>Camp</name></wpt><wpt lat="46.1" lon="14.0"><name>Fuel</name></wpt>
        <trk><name>Day 1</name><trkseg><trkpt lat="46.0" lon="14.0"/><trkpt lat="46.1" lon="14.0"/></trkseg></trk>
        <trk><name>Day 2</name><trkseg><trkpt lat="46.1" lon="14.0"/><trkpt lat="46.2" lon="14.0"/></trkseg></trk></gpx>"""

    private fun importMixed(repo: GpxRepository) = repo.importFile(File(tmp, "Mixed.gpx").apply { writeText(mixed) })

    @Test
    fun `deleting the POIs of a file keeps its tracks with their settings`() {
        val ctx = FakeContext(tmp)
        val repo = GpxRepository(ctx)
        val entry = importMixed(repo)
        repo.setHidden(setOf("Mixed.gpx#1", "Mixed.gpx#poi", "Mixed.gpx#poi:46000000,14000000", "other.gpx#poi"))
        repo.setChosenColors(mapOf("Mixed.gpx#0" to -5))
        repo.activeKey = "Mixed.gpx#0"

        val left = repo.delete(entry, GpxPart.POIS)
        for (e in listOf(left!!, GpxRepository(ctx).loadAll().single())) {
            assertEquals(listOf("Day 1", "Day 2"), e.gpx.tracks.map { it.name })
            assertEquals(emptyList(), e.gpx.waypoints)
        }
        assertEquals(setOf("Mixed.gpx#1", "other.gpx#poi"), repo.hiddenKeys())
        assertEquals(mapOf("Mixed.gpx#0" to -5), repo.chosenColors())
        assertEquals("Mixed.gpx#0", repo.activeKey)
        assertEquals(mixed, entry.file.readText(), "the file itself stays whole")

        // Then the tracks too: nothing is left, the file goes
        assertNull(repo.delete(left, GpxPart.TRACKS))
        assertFalse(entry.file.exists())
        assertNull(repo.activeKey)
    }

    @Test
    fun `deleting the tracks of a file keeps its POIs, also after a new name`() {
        val ctx = FakeContext(tmp)
        val repo = GpxRepository(ctx)
        val entry = importMixed(repo)
        repo.setHidden(setOf("Mixed.gpx#1", "Mixed.gpx#poi"))
        repo.setChosenColors(mapOf("Mixed.gpx#0" to -5))
        repo.activeKey = "Mixed.gpx#0"

        val left = repo.delete(entry, GpxPart.TRACKS)!!
        assertEquals(setOf("Mixed.gpx#poi"), repo.hiddenKeys())
        assertEquals(emptyMap(), repo.chosenColors())
        assertNull(repo.activeKey)
        repo.rename(left, "Camps")
        val renamed = GpxRepository(ctx).loadAll().single()
        assertEquals("Camps.gpx", renamed.file.name)
        assertEquals(emptyList(), renamed.gpx.tracks)
        assertEquals(listOf("Camp", "Fuel"), renamed.gpx.waypoints.map { it.name })
    }

    @Test
    fun `a file imported again or deleted as a whole has all its parts back`() {
        val ctx = FakeContext(tmp)
        val repo = GpxRepository(ctx)
        fun parts() = GpxRepository(ctx).loadAll().single().gpx.let { it.tracks.size to it.waypoints.size }
        repo.delete(importMixed(repo), GpxPart.POIS)
        assertEquals(2 to 0, parts())
        val again = importMixed(repo)
        assertEquals("Mixed.gpx", again.file.name, "no second copy")
        assertEquals(2 to 2, parts())
        repo.delete(again, GpxPart.TRACKS)
        repo.deleteFile("Mixed.gpx")
        importMixed(repo)
        assertEquals(2 to 2, parts())
    }

    @Test
    fun `a file named after its only track keeps that title without it`() {
        val ctx = FakeContext(tmp)
        val xml = mixed.replace(Regex("<trk><name>Day 2.*</trk>"), "")
        val entry = GpxRepository(ctx).importFile(File(tmp, "x.gpx").apply { writeText(xml) })
        assertEquals("Day 1", entry.title)
        assertEquals("Day 1", GpxRepository(ctx).delete(entry, GpxPart.TRACKS)!!.title)
        assertEquals("Day 1", GpxRepository(ctx).loadAll().single().title)
    }

    @Test
    fun `the title is the file's name, else its only track's own name, else the file name`() {
        val f = File("x.gpx")
        val named = straightTrack(name = "Day 1")
        val unnamed = app.northstar.core.gpx.Track("x 1", named.points, hasOwnName = false)
        assertEquals("File", GpxRepository.Entry(f, GpxFile("File", listOf(named), emptyList())).title)
        assertEquals("Day 1", GpxRepository.Entry(f, GpxFile(null, listOf(named), emptyList())).title)
        assertEquals("x", GpxRepository.Entry(f, GpxFile(null, listOf(unnamed), emptyList())).title)
        assertEquals("x", GpxRepository.Entry(f, GpxFile(null, listOf(named, named), emptyList())).title)
        assertEquals("x.gpx#2", GpxRepository.Entry(f, GpxFile(null, emptyList(), emptyList())).trackKey(2))
    }
}
