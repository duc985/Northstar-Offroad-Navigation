package app.northstar.settings

import app.northstar.gpx.GpxRepository
import app.northstar.gpx.MemoryTree
import app.northstar.gpx.SyncFolder
import app.northstar.testing.FakeContext
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsFileTest {
    @TempDir lateinit var tmp: File
    private val cloud = MemoryTree()
    private val a = "aaaaaaaaaaaaaaaa"
    private val b = "bbbbbbbbbbbbbbbb"

    /** An app on a device with the sync folder chosen. */
    private fun device(name: String, app: String = "io.github.duc985.northstar") = object : FakeContext(File(tmp, name)) { override fun getPackageName() = app }
        .apply { getSharedPreferences("sync_folder", 0).edit().putString("tree", "test").putString("base", "root").putString("label", "northstar").apply() }
    private val tablet by lazy { device("tablet") }
    private fun file(context: FakeContext = tablet, me: String = a) = SettingsFile(context, SyncFolder(context, GpxRepository(context)) { cloud }, me)
    private fun settings(n: Int, me: String? = null) = "{\n  \"format\": \"northstar-settings\",\n  ${me?.let { "\"installation\": \"$it\",\n  " }.orEmpty()}\"n\": $n\n}"

    @Test
    fun `every save goes over the last one`() {
        file().save(settings(1, a), "one"); file().save(settings(2, a), "two")
        assertEquals(setOf(file().name), cloud.paths())
        assertEquals(settings(2, a), cloud.text(file().name))
        assertEquals("two", file().last!!.settings)
        assertTrue(file().savedAtMs > 0)
    }

    @Test
    fun `a save that failed leaves the old file and is still due`() {
        file().save(settings(1, a), "one")
        cloud.writesOnly = 20
        assertFailsWith<Exception> { file().save(settings(2, a), "two") }
        assertEquals(settings(1, a), cloud.text(file().name))
        assertEquals("one", file().last!!.settings)
    }

    @Test
    fun `a folder that was deleted is told from a file that can't be written`() {
        assertTrue(file().folderReachable)
        cloud.writesOnly = 20
        assertFailsWith<Exception> { file().save(settings(1, a), "one") }
        assertTrue(file().folderReachable)
        cloud.broken = true // the permission stays
        assertTrue(file().hasFolder); assertFalse(file().folderReachable)
    }

    @Test
    fun `devices and test apps in one folder never write over each other`() {
        val phone = device("phone"); val test = device("test", "app.northstar.look")
        // The same model with the same beginning of its id
        val twin = device("twin"); val c = "aaaacccccccccccc"; val d = "dddddddddddddddd"
        for (n in 1..2) { file().save(settings(n, a), ""); file(phone, b).save(settings(n + 10, b), ""); file(test, d).save(settings(n + 20, d), ""); file(twin, c).save(settings(n + 30, c), "") }
        assertEquals(4, cloud.paths().size, "${cloud.paths()}")
        assertEquals(settings(2, a), String(file().newest(onlyOwn = true)!!.bytes))
        assertEquals(settings(12, b), String(file(phone, b).newest(onlyOwn = true)!!.bytes))
        assertEquals(settings(32, c), String(file(twin, c).newest(onlyOwn = true)!!.bytes))
        assertNotEquals(file().name, file(test, d).name)
    }

    @Test
    fun `after a reinstall the own file is found`() {
        file().save(settings(1, a), "one"); file(device("phone"), b).save(settings(2, b), "two")
        val again = file(device("tablet again"))
        assertNull(again.last)
        assertEquals(settings(1, a), String(again.newest(onlyOwn = true)!!.bytes))
    }

    @Test
    fun `of the files of older versions the newest whole one is offered`() {
        assertNull(file().newest())
        cloud.put("northstar-settings.json", settings(0)); cloud.put("northstar-settings (1).json", settings(1)); cloud.put("northstar-settings (2).json", settings(2))
        cloud.put("northstar-settings (3).json", settings(3).dropLast(5)); cloud.put("my northstar-settings.json", settings(4)); cloud.put("tracks/northstar-settings.json", settings(5))
        cloud.put("northstar-settings (4).json", "{\n  \"format\": \"other\"\n}")
        val found = file().newest()!!
        assertEquals("northstar-settings (2).json", found.name); assertFalse(found.own)
        assertNull(file().newest(onlyOwn = true))
        file().save(settings(6, a), "")
        assertEquals(settings(0), cloud.text("northstar-settings.json"), "the old ones stay as they are")
    }

    @Test
    fun `without access to the folder there is no file`() {
        cloud.readable = false
        assertFalse(file().hasFolder); assertNull(file().newest())
        assertEquals("northstar", file().folderName)
    }
}
