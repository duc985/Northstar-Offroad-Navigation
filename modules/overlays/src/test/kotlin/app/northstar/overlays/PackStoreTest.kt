package app.northstar.overlays

import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackStoreTest {
    @TempDir lateinit var dir: File
    private val server = HashMap<String, ByteArray>()
    private val asked = ArrayList<String>()

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun list(date: String, data: ByteArray, key: String = "uk-wales") = """{"version":1,"updated":"$date","packs":[{"key":"$key",
        "title":"UK byways","region":"Wales","kind":"rights","minZoom":8,"maxZoom":14,"tilePx":512,"bytes":${data.size},"sha256":"${sha(data)}",
        "bounds":[51.0,-5.0,53.0,-3.0],"source":"s","dataDate":"d","license":"l","attribution":"a","color":"#AEEA00","lineLabel":"BOAT"}]}"""

    private fun publish(date: String, data: ByteArray) {
        server["manifest.json"] = list(date, data).toByteArray()
        server["packs/uk-wales-${sha(data).take(12)}.mbtiles"] = data
    }

    private fun store(bundled: String) = PackStore(dir, { bundled }) { path ->
        asked += path
        (server[path] ?: throw FileNotFoundException(path)).inputStream()
    }

    private val v1 = ByteArray(200_000) { it.toByte() }
    private val v2 = ByteArray(150_000) { (it * 7).toByte() }

    @Test
    fun `downloads a pack and replaces it by a newer one`() {
        val s = store(list("2026-12-01", v1)); publish("2026-12-01", v1)
        val old = s.catalog().packs.single()
        assertNull(s.file(old)); assertTrue(asked.isEmpty(), "reading the list needs no network")
        val seen = ArrayList<Int>()
        s.download(old) { seen += it }
        assertEquals(100, seen.last()); assertEquals(seen.sorted().distinct(), seen)
        assertContentEquals(v1, s.file(old)!!.readBytes()); assertTrue(s.isCurrent(old))

        publish("2027-01-10", v2)
        val new = s.refresh().packs.single()
        assertFalse(s.isCurrent(new)); assertContentEquals(v1, s.file(new)!!.readBytes(), "the old one stays usable")
        s.download(new) {}
        assertContentEquals(v2, s.file(new)!!.readBytes()); assertEquals(v2.size.toLong(), s.bytes("uk-wales"))
        s.delete("uk-wales"); assertNull(s.file(new))
    }

    @Test
    fun `damaged, short or too long downloads leave nothing behind`() {
        val s = store(list("2026-12-01", v1)); val pack = s.catalog().packs.single()
        val path = "packs/uk-wales-${pack.sha256.take(12)}.mbtiles"
        for (bad in listOf(v1.copyOf().also { it[5] = 9 }, v1.copyOf(1000), v1 + 1)) {
            server[path] = bad
            assertFailsWith<java.io.IOException> { s.download(pack) {} }
            assertNull(s.file(pack)); assertTrue(dir.list().orEmpty().isEmpty())
        }
    }

    @Test
    fun `a failed update keeps the old pack`() {
        val s = store(list("2026-12-01", v1)); publish("2026-12-01", v1)
        s.download(s.catalog().packs.single()) {}
        publish("2027-01-10", v2); server.keys.removeAll { it.endsWith(".mbtiles") }
        val new = s.refresh().packs.single()
        assertFailsWith<java.io.IOException> { s.download(new) {} }
        assertContentEquals(v1, s.file(new)!!.readBytes())
    }

    @Test
    fun `the newer list wins, a broken one is not saved`() {
        publish("2026-12-10", v1)
        assertEquals("2026-12-10", store(list("2026-12-01", v2)).refresh().updated)
        assertEquals("2026-12-10", store(list("2026-12-01", v2)).catalog().updated)
        assertEquals("2027-02-01", store(list("2027-02-01", v2)).catalog().updated, "app update")
        assertEquals("2027-02-01", store(list("2027-02-01", v2)).refresh().updated, "stale server")
        server["manifest.json"] = "<html>".toByteArray()
        assertFailsWith<IllegalArgumentException> { store(list("2026-12-01", v2)).refresh() }
        assertEquals("2026-12-10", store(list("2026-12-01", v2)).catalog().updated)
        File(dir, "manifest.json").writeText("{")
        assertEquals("2026-12-01", store(list("2026-12-01", v2)).catalog().updated)
    }

    @Test
    fun `the list of the app can be read`() {
        val packs = store(File("src/main/assets/overlays/manifest.json").readText()).catalog().packs
        assertEquals(8, packs.size)
    }

    @Test
    fun `packs whose keys start alike do not touch each other`() {
        val s = store(list("2026-12-01", v1)); publish("2026-12-01", v1)
        s.download(s.catalog().packs.single()) {}
        s.delete("uk"); assertEquals(v1.size.toLong(), s.bytes("uk-wales")); assertEquals(0L, s.bytes("uk"))
    }
}
