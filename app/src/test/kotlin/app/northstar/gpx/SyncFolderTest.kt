package app.northstar.gpx

import android.content.Context
import app.northstar.core.gpx.PoiFile
import app.northstar.core.gpx.Waypoint
import app.northstar.testing.FakeContext
import app.northstar.testing.gpxXml
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SyncFolderTest {
    @TempDir lateinit var tmp: File
    private var cloud = MemoryTree()
    private val context by lazy {
        FakeContext(tmp).apply { getSharedPreferences("sync_folder", Context.MODE_PRIVATE).edit().putString("tree", "test").putString("base", "root").apply() }
    }
    private val repo by lazy { GpxRepository(context) }
    private val folder by lazy { SyncFolder(context, repo) { cloud } }

    private fun sync() = folder.sync(emptyList()).also { assertNotNull(it); assertEquals(null, it.error) }!!
    private fun listed() = repo.loadAll().associate { it.file.name to it.gpx }
    private fun pois(vararg names: String) = names.fold(null as String?) { xml, n -> PoiFile.append(xml, n, 10.0 + n.length * 0.01, -30.0, null) }!!
    private fun poisIn(xml: String) = Regex("<name>([^<]*)</name>").findAll(xml).map { it.groupValues[1] }.toList() - PoiFile.NAME

    @Test
    fun `the list follows the folder, one level of subfolders included`() {
        cloud.put("tracks/A.gpx", gpxXml("A")); cloud.put("tracks/Day 1/B.gpx", gpxXml("B")); cloud.put("tracks/Day 1/deep/C.gpx", gpxXml("C"))
        cloud.put("tracks/broken.gpx", "nope")
        val first = sync()
        assertEquals(2 to 1, first.added to first.failed)
        assertEquals(setOf("A.gpx", "B.gpx"), listed().keys)
        assertEquals(mapOf("B.gpx" to "Day 1"), folder.folders)
        assertFalse(sync().changedTracks, "nothing new")

        cloud.put("tracks/A.gpx", gpxXml("A2")); cloud.remove("tracks/Day 1/B.gpx")
        val then = sync()
        assertEquals(1 to 1, then.updated to then.removed)
        assertEquals("A2", listed().getValue("A.gpx").tracks.single().name)
        assertEquals(setOf("A.gpx"), listed().keys)
        assertTrue(File(tmp, "files/gpx").listFiles()!!.none { it.name.startsWith(".") }, "nothing left behind")
    }

    @Test
    fun `an unreadable folder empties nothing`() {
        cloud.put("tracks/A.gpx", gpxXml("A")); sync()
        cloud.broken = true
        assertNotNull(folder.sync(emptyList())!!.error)
        cloud.broken = false; cloud.readable = false
        assertNotNull(folder.sync(emptyList())!!.error)
        assertEquals(setOf("A.gpx"), listed().keys)
    }

    @Test
    fun `a new content that breaks off leaves the old one`() {
        cloud.put("tracks/A.gpx", gpxXml("A")); sync()
        cloud.put("tracks/A.gpx", gpxXml("A2")); cloud.breaksAfter = 40
        assertEquals(1, folder.sync(emptyList())!!.failed)
        assertEquals("A", listed().getValue("A.gpx").tracks.single().name)
        cloud.breaksAfter = null
        assertEquals(1, sync().updated, "tried again")
    }

    @Test
    fun `renamed here and there, umlauts of a Latin-1 file included`() {
        val latin = """<?xml version="1.0" encoding="ISO-8859-1"?><gpx version="1.1"><wpt lat="10.0" lon="-30.0"><name>Hütte</name></wpt></gpx>"""
        cloud.put("tracks/Day 1/old.gpx", latin.toByteArray(Charsets.ISO_8859_1)); sync()
        assertTrue(folder.rename(repo.loadAll().single(), "Neu"))
        assertEquals(setOf("tracks/Day 1/Neu.gpx"), cloud.paths())
        assertTrue("Hütte" in cloud.text("tracks/Day 1/Neu.gpx"))
        assertFalse(sync().changedTracks, "known by its new name")
    }

    @Test
    fun `an own POI goes to the folder and is built on what is there`() {
        assertTrue(folder.addPoi("Camp", 10.0, -30.0, null))
        assertEquals(listOf("Camp"), poisIn(cloud.text("poi/My POIs.gpx")))
        // Deleted here, still in the folder
        repo.delete(repo.loadAll().single())
        assertTrue(folder.addPoi("Ford", 10.1, -30.0, null))
        assertEquals(listOf("Camp", "Ford"), poisIn(cloud.text("poi/My POIs.gpx")))
        assertTrue(folder.removePoi("My POIs.gpx", Waypoint(10.0, -30.0, "Camp", null)))
        assertEquals(listOf("Ford"), poisIn(cloud.text("poi/My POIs.gpx")))
        assertFalse(sync().changedTracks)
    }

    @Test
    fun `own POIs in the folder that can't be read are never replaced by a new one`() {
        cloud.put("poi/My POIs.gpx", pois("One", "Three")); cloud.breaksAfter = 20
        assertFailsWith<IOException> { folder.addPoi("New", 10.0, -30.0, null) }
        assertEquals(listOf("One", "Three"), poisIn(cloud.text("poi/My POIs.gpx")))
    }

    @Test
    fun `a recording is copied once, and not again after it was deleted there`() {
        val ride = File(tmp, "ride.gpx").apply { writeText(gpxXml("Ride")) }
        assertEquals(1, folder.sync(listOf(ride))!!.uploaded)
        assertEquals(gpxXml("Ride"), cloud.text("recordings/ride.gpx"))
        cloud.remove("recordings/ride.gpx")
        assertEquals(0, folder.sync(listOf(ride))!!.uploaded)
    }

    @Test
    fun `a name with umlauts is the same in the list and in the folder`() {
        cloud.put("tracks/old.gpx", gpxXml("old")); sync()
        assertTrue(folder.rename(repo.loadAll().single(), "Prüf Straße"))
        assertEquals(setOf("tracks/Prüf Straße.gpx"), cloud.paths())
        assertEquals(setOf("Prüf Straße.gpx"), listed().keys)
        assertFalse(sync().changedTracks)
    }

    @Test
    fun `a file named with replaced letters stays one file, and the next renaming gives it its name`() {
        cloud.put("tracks/Pr_f Stra_e.gpx", gpxXml("Prüf Straße")); sync()
        assertFalse(sync().changedTracks)
        assertEquals(setOf("Pr_f Stra_e.gpx"), listed().keys)
        assertTrue(folder.rename(repo.loadAll().single(), "Prüf Straße"))
        assertEquals(setOf("tracks/Prüf Straße.gpx"), cloud.paths())
        assertEquals(setOf("Prüf Straße.gpx"), listed().keys)
        assertFalse(sync().changedTracks)
    }

    @Test
    fun `another folder gets all recordings, and the list keeps its tracks`() {
        val rides = listOf("a", "b").map { n -> File(tmp, "$n.gpx").apply { writeText(gpxXml(n)) } }
        cloud.put("tracks/A.gpx", gpxXml("A"))
        folder.connect("content://docs/tree/one", "root", "one")
        assertEquals(2, folder.sync(rides)!!.uploaded)
        // The same folder picked again, from the folder above it: nothing is done twice
        folder.connect("content://docs/tree/above", "root", "one")
        folder.sync(rides)!!.let { assertEquals(0, it.uploaded); assertFalse(it.changedTracks) }

        cloud = MemoryTree()
        folder.connect("content://docs/tree/two", "root/other", "two")
        folder.sync(rides)!!.let { assertEquals(2 to 0, it.uploaded to it.removed) }
        assertEquals(setOf("A.gpx"), listed().keys)
        // The old content put into the new folder later: the copies in the list are taken over
        cloud.put("other/tracks/A.gpx", gpxXml("A"))
        folder.sync(rides)
        assertEquals(setOf("A.gpx"), listed().keys)
    }

    @Test
    fun `the settings file is replaced, never put beside the old one`() {
        folder.put("s.json", "{one}".toByteArray()); folder.put("s.json", "{two}".toByteArray())
        assertEquals("{two}", cloud.text("s.json"))
        assertEquals(setOf("s.json"), cloud.paths())
        assertFalse(sync().changedTracks, "no track")
    }

    @Test
    fun `a settings file that can't be written completely keeps its old content`() {
        folder.put("s.json", "{the old one}".toByteArray())
        cloud.writesOnly = 4
        assertFailsWith<IOException> { folder.put("s.json", "{the new one}".toByteArray()) }
        assertEquals("{the old one}", cloud.text("s.json"))
        // The same without an error from the folder's app
        cloud.writesOnly = 4; cloud.silent = true
        assertFailsWith<IOException> { folder.put("s.json", "{the new one}".toByteArray()) }
        assertEquals("{the old one}", cloud.text("s.json"))
    }
}

/** A sync folder in memory; ids are paths below "root". Every change gets a new time. */
internal class MemoryTree : SyncTree {
    private class Node(val dir: Boolean, var bytes: ByteArray = ByteArray(0), var time: Long = 0)
    private val nodes = sortedMapOf<String, Node>()
    private var now = 1L
    var broken = false
    /** Reading ends with an error after so many bytes. */
    var breaksAfter: Int? = null
    /** The next write ends after so many bytes, with an error unless [silent]. */
    var writesOnly: Int? = null
    var silent = false
    /** Called before every change and at every stage of a write (emptied, half, whole): the app could be ended there. */
    var onStep: (() -> Unit)? = null
    /** No folder app lets a file be renamed. */
    var keepsNames = false
    override var readable = true

    fun put(path: String, text: String) = put(path, text.toByteArray())
    fun put(path: String, bytes: ByteArray) {
        val parts = path.split('/')
        for (n in 1 until parts.size) nodes.getOrPut("root/" + parts.take(n).joinToString("/")) { Node(true) }
        nodes["root/$path"] = Node(false, bytes, ++now)
    }
    fun remove(path: String) { nodes.remove("root/$path") }
    fun text(path: String) = nodes.getValue("root/$path").bytes.decodeToString()
    fun paths() = nodes.filterValues { !it.dir }.keys.map { it.removePrefix("root/") }.toSet()

    override fun children(parentId: String): List<SyncTree.Child> {
        if (broken) throw IOException("gone")
        return nodes.filterKeys { it.substringBeforeLast('/') == parentId }.map { (id, n) -> SyncTree.Child(id, id.substringAfterLast('/'), n.dir, n.bytes.size.toLong(), n.time) }
    }
    fun copy() = MemoryTree().also { c -> nodes.forEach { (id, n) -> c.nodes[id] = Node(n.dir, n.bytes, n.time) }; c.now = now }
    private fun set(id: String, bytes: ByteArray) { nodes.getValue(id).let { it.bytes = bytes; it.time = ++now }; onStep?.invoke() }

    override fun create(parentId: String, name: String, dir: Boolean): String {
        onStep?.invoke()
        return "$parentId/$name".also { check(it !in nodes); nodes[it] = Node(dir, time = ++now) }
    }
    override fun read(id: String) = nodes.getValue(id).bytes.let { b ->
        val end = breaksAfter ?: return@let ByteArrayInputStream(b)
        object : ByteArrayInputStream(b, 0, minOf(end, b.size)) {
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also { if (it < 0) throw IOException("broken off") }
        }
    }
    override fun write(id: String): OutputStream {
        onStep?.invoke()
        set(id, ByteArray(0))
        return object : ByteArrayOutputStream() {
            override fun close() {
                val end = writesOnly.also { writesOnly = null }
                val all = toByteArray()
                if (end != null) { set(id, all.copyOf(minOf(end, all.size))); if (silent) return else throw IOException("full") }
                set(id, all.copyOf(all.size / 2)); set(id, all)
            }
        }
    }
    override fun rename(id: String, name: String): String {
        if (keepsNames) throw IOException("not supported")
        onStep?.invoke()
        return "${id.substringBeforeLast('/')}/$name".also { nodes[it] = nodes.remove(id)!!; onStep?.invoke() }
    }
}
