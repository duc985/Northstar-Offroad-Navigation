package app.northstar.gpx

import android.content.Context
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.PoiFile
import app.northstar.core.gpx.Waypoint
import app.northstar.testing.FakeContext
import app.northstar.testing.FakePrefs
import app.northstar.testing.gpxXml
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Writing GPX files to the sync folder while the app is ended, the storage is full or the folder's app refuses. */
class SyncFolderBreakOffTest {
    @TempDir lateinit var tmp: File

    /** The app with its storage and the sync folder. */
    private class Device(val root: File, val cloud: MemoryTree = MemoryTree(), prefs: Map<String, FakePrefs> = emptyMap()) {
        val context = FakeContext(root).also { c ->
            c.prefs.putAll(prefs)
            c.getSharedPreferences("sync_folder", Context.MODE_PRIVATE).edit().putString("tree", "test").putString("base", "root").apply()
        }
        val repo = GpxRepository(context)
        val folder = SyncFolder(context, repo) { cloud }
        val ride = File(root, "ride.gpx")

        fun sync(recordings: List<File> = emptyList()) = folder.sync(recordings)!!
        fun local(name: String) = File(root, "files/gpx/$name").readText()
        fun entry(name: String) = repo.loadAll().single { it.file.name == name }
        fun names() = repo.loadAll().map { it.file.name }.toSet()

        /** As if the app were ended now and started again. */
        fun restarted(to: File): Device {
            root.copyRecursively(to)
            val prefs = context.prefs.mapValues { (_, p) -> FakePrefs().also { it.values.putAll(p.values) } }
            return Device(to, cloud.copy(), prefs)
        }
    }

    /** Runs [change] and returns the devices on which the app was ended at each of its steps in the folder. */
    private fun endedAtEveryStep(prepare: Device.() -> Unit, change: Device.() -> Unit): List<Device> {
        val device = Device(File(tmp, "device").apply { mkdirs() }).apply(prepare)
        val ended = mutableListOf<Device>()
        device.cloud.onStep = { ended += device.restarted(File(tmp, "ended${ended.size}")) }
        device.change()
        assertTrue(ended.size >= 4, "${ended.size} steps")
        return ended
    }

    private fun MemoryTree.assertAllWhole(step: Int) = paths().forEach { p ->
        assertTrue(runCatching { GpxParser.parse(text(p).byteInputStream()) }.isSuccess, "$p is broken after step $step")
    }

    private fun pois(vararg names: String) = names.fold(null as String?) { xml, n -> PoiFile.append(xml, n, 10.0, -30.0, null) }!!
    private val one = Waypoint(10.0, -30.0, "One", null)

    private fun finishedByItself(path: String, prepare: Device.() -> Unit, change: Device.() -> Unit, expected: Device.() -> Unit) =
        endedAtEveryStep(prepare, change).forEachIndexed { step, d ->
            d.folder.finishWrites()
            d.cloud.assertAllWhole(step) // at the start already
            val r = d.sync()
            assertEquals(0 to 0, r.failed to r.unsaved, "step $step")
            assertEquals(setOf(path), d.cloud.paths(), "step $step")
            assertEquals(setOf(path.substringAfterLast('/')), d.names(), "step $step")
            assertEquals(d.local(path.substringAfterLast('/')), d.cloud.text(path), "step $step")
            d.expected()
            assertFalse(d.sync().changedTracks, "step $step")
            assertTrue(File(d.root, "cache").listFiles().orEmpty().isEmpty(), "nothing left behind, step $step")
        }

    @Test
    fun `ended while the first POI is written`() =
        finishedByItself("poi/My POIs.gpx", { sync() }, { assertTrue(folder.addPoi("Camp", 10.0, -30.0, null)) }) { assertTrue("Camp" in local("My POIs.gpx")) }

    @Test
    fun `ended while another POI is added`() =
        finishedByItself("poi/My POIs.gpx", { cloud.put("poi/My POIs.gpx", pois("One", "Two")); sync() }, { assertTrue(folder.addPoi("Camp", 10.0, -30.0, null)) }) {
            assertTrue(listOf("One", "Two", "Camp").all { it in local("My POIs.gpx") })
        }

    @Test
    fun `ended while a POI is changed or removed`() {
        finishedByItself("poi/Day 1/Trip.gpx", { cloud.put("poi/Day 1/Trip.gpx", pois("One", "Two")); sync() }, { assertTrue(folder.changePoi("Trip.gpx", one, one.copy(name = "Ford"))) }) {
            assertTrue("Ford" in local("Trip.gpx"))
        }
        tmp.listFiles()!!.forEach { it.deleteRecursively() }
        finishedByItself("poi/Trip.gpx", { cloud.put("poi/Trip.gpx", pois("One", "Two")); sync() }, { assertTrue(folder.removePoi("Trip.gpx", one)) }) {
            assertFalse("One" in local("Trip.gpx"))
        }
    }

    @Test
    fun `ended while a track is renamed`() =
        finishedByItself("tracks/Day 1/Neu.gpx", { cloud.put("tracks/Day 1/old.gpx", gpxXml("old")); sync() }, { assertTrue(folder.rename(entry("old.gpx"), "Neu")) }) {
            assertEquals("Neu", entry("Neu.gpx").title)
            assertEquals(mapOf("Neu.gpx" to "Day 1"), folder.folders)
        }

    @Test
    fun `ended while a recording is copied or renamed`() {
        endedAtEveryStep({ ride.writeText(gpxXml("Ride")); sync() }, { assertEquals(1, sync(listOf(ride)).uploaded) }).forEachIndexed { step, d ->
            d.sync(listOf(d.ride))
            assertEquals(gpxXml("Ride"), d.cloud.text("recordings/ride.gpx"), "step $step")
        }
        tmp.listFiles()!!.forEach { it.deleteRecursively() }
        fun Device.renamed() = File(root, "Pass.gpx")
        endedAtEveryStep({ ride.writeText(gpxXml("Ride")); sync(listOf(ride)) }, { renamed().writeText(gpxXml("Pass")); ride.delete(); folder.renameRecording("ride.gpx", renamed()) }).forEachIndexed { step, d ->
            d.sync(listOf(d.renamed()))
            d.cloud.assertAllWhole(step)
            assertEquals(gpxXml("Pass"), d.cloud.text("recordings/Pass.gpx"), "step $step")
        }
    }

    @Test
    fun `a full storage leaves the old file, and the next sync brings the change`() {
        val d = Device(tmp)
        d.cloud.put("poi/Trip.gpx", pois("One", "Two")); d.sync()
        d.cloud.writesOnly = 30
        assertFalse(d.folder.changePoi("Trip.gpx", one, one.copy(name = "Ford")))
        assertEquals(pois("One", "Two"), d.cloud.text("poi/Trip.gpx"))
        // Still full: told, and the rider's change stays
        d.cloud.writesOnly = 30
        d.sync().let { assertEquals(1, it.unsaved); assertFalse(it.changedTracks) }
        assertTrue("Ford" in d.local("Trip.gpx"))
        assertEquals(0, d.sync().unsaved)
        assertEquals(d.local("Trip.gpx"), d.cloud.text("poi/Trip.gpx"))
    }

    @Test
    fun `what came from the cloud after a write broke off is not written over`() {
        val d = Device(tmp)
        d.cloud.put("poi/Trip.gpx", pois("One", "Two")); d.sync()
        d.cloud.writesOnly = 30
        assertFalse(d.folder.changePoi("Trip.gpx", one, one.copy(name = "Ford")))
        d.cloud.put("poi/Trip.gpx", pois("From home"))
        d.sync().let { assertEquals(1 to 0, it.updated to it.unsaved) }
        assertEquals(pois("From home"), d.cloud.text("poi/Trip.gpx"))
        assertEquals(pois("From home"), d.local("Trip.gpx"))
    }

    @Test
    fun `deleted in the cloud after a write broke off stays deleted`() {
        val d = Device(tmp)
        d.cloud.put("poi/Trip.gpx", pois("One", "Two")); d.sync()
        d.cloud.writesOnly = 30
        assertFalse(d.folder.changePoi("Trip.gpx", one, one.copy(name = "Ford")))
        d.cloud.remove("poi/Trip.gpx")
        assertEquals(1, d.sync().removed)
        assertEquals(emptySet(), d.cloud.paths() + d.names())
    }

    @Test
    fun `a subfolder deleted after a write broke off doesn't hold up the sync`() {
        val d = Device(tmp)
        d.cloud.put("poi/Day 1/Trip.gpx", pois("One", "Two")); d.sync()
        d.cloud.writesOnly = 30
        assertFalse(d.folder.changePoi("Trip.gpx", one, one.copy(name = "Ford")))
        d.cloud.remove("poi/Day 1/Trip.gpx"); d.cloud.remove("poi/Day 1")
        d.sync().let { assertEquals(1 to 0, it.removed to it.unsaved) }
    }

    @Test
    fun `a change while the folder is out of reach gets there later, but never over something newer`() {
        val d = Device(tmp)
        d.cloud.put("poi/Trip.gpx", pois("One", "Two")); d.sync()
        d.cloud.broken = true
        assertFalse(d.folder.changePoi("Trip.gpx", one, one.copy(name = "Ford")))
        assertFalse(d.folder.addPoi("Camp", 10.0, -30.0, null))
        d.cloud.broken = false
        d.sync().let { assertEquals(0, it.unsaved); assertFalse(it.changedTracks) }
        assertEquals(d.local("Trip.gpx"), d.cloud.text("poi/Trip.gpx"))
        assertEquals(d.local("My POIs.gpx"), d.cloud.text("poi/My POIs.gpx"))

        d.cloud.broken = true
        assertFalse(d.folder.changePoi("Trip.gpx", one.copy(name = "Ford"), one))
        d.cloud.broken = false
        d.cloud.put("poi/Trip.gpx", pois("From home"))
        d.sync()
        assertEquals(pois("From home"), d.cloud.text("poi/Trip.gpx"))
        assertEquals(pois("From home"), d.local("Trip.gpx"))
    }

    @Test
    fun `renamed after a write broke off, with the folder out of reach`() {
        val d = Device(tmp)
        d.cloud.put("poi/Trip.gpx", pois("One", "Two")); d.sync()
        d.cloud.writesOnly = 30
        assertFalse(d.folder.changePoi("Trip.gpx", one, one.copy(name = "Ford")))
        d.cloud.broken = true
        assertFalse(d.folder.rename(d.entry("Trip.gpx"), "Neu"))
        d.cloud.broken = false
        d.sync()
        assertEquals(setOf("poi/Neu.gpx"), d.cloud.paths())
        assertTrue("Ford" in d.local("Neu.gpx"))
        assertEquals(d.local("Neu.gpx"), d.cloud.text("poi/Neu.gpx"))
    }

    @Test
    fun `a folder that can't rename files gets the content and goes on syncing`() {
        val d = Device(tmp)
        d.cloud.put("tracks/old.gpx", gpxXml("old")); d.sync()
        d.cloud.keepsNames = true
        assertFalse(d.folder.rename(d.entry("old.gpx"), "Neu"))
        d.sync().let { assertEquals(0, it.unsaved); assertFalse(it.changedTracks) }
        assertEquals(d.local("Neu.gpx"), d.cloud.text("tracks/old.gpx"))
        d.cloud.put("tracks/old.gpx", gpxXml("newer"))
        assertEquals(1, d.sync().updated)
    }

    @Test
    fun `another sync folder has nothing to do with a write that broke off`() {
        val d = Device(tmp)
        d.cloud.put("poi/Trip.gpx", pois("One", "Two")); d.sync()
        d.cloud.writesOnly = 30
        assertFalse(d.folder.changePoi("Trip.gpx", one, one.copy(name = "Ford")))
        d.cloud.put("other/poi/Trip.gpx", pois("Other"))
        d.folder.connect("content://docs/tree/two", "root/other", "two")
        d.sync()
        assertEquals(pois("Other"), d.cloud.text("other/poi/Trip.gpx"))
    }

    @Test
    fun `without room for the old content the file is not touched`() {
        var written = false
        val noRoom = File(tmp, "missing/backup")
        assertFailsWith<IOException> { SafeReplace(noRoom).write({ "new".byteInputStream() }, { "old".byteInputStream() }, { written = true; java.io.ByteArrayOutputStream() }) }
        assertFalse(written)
    }
}
