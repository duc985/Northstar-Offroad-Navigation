package app.northstar.brouter

import app.northstar.core.download.DownloadEnded
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SegmentStoreTest {
    @TempDir lateinit var dir: File
    @Volatile private var content = Random(1).nextBytes(900_000)
    @Volatile private var etag = "\"1\""
    private val ranges = mutableListOf<String?>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val range = ex.requestHeaders.getFirst("Range"); val ifRange = ex.requestHeaders.getFirst("If-Range")
            ranges += range
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()?.takeIf { ifRange == null || ifRange == etag }
            when {
                ex.requestURI.path != "/E10_N45.rd5" -> ex.sendResponseHeaders(404, -1)
                from != null && from >= content.size -> ex.sendResponseHeaders(416, -1)
                else -> {
                    val body = if (from != null) content.copyOfRange(from, content.size) else content
                    ex.responseHeaders.add("ETag", etag)
                    ex.sendResponseHeaders(if (from != null) 206 else 200, body.size.toLong())
                    runCatching { ex.responseBody.write(body) }
                }
            }
            ex.close()
        }
        start()
    }

    @AfterEach fun stop() = server.stop(0)

    private fun store(free: Long = Long.MAX_VALUE, verify: (File) -> String? = { null }) = SegmentStore(dir, verify, open = { url, from ->
        (URL(url.replace(SegmentStore.BASE, "http://127.0.0.1:${server.address.port}/")).openConnection() as HttpURLConnection)
            .apply { if (from > 0) setRequestProperty("Range", "bytes=$from-") }
    }, freeBytes = { free }, sleep = {})

    private val file get() = File(dir, "E10_N45.rd5")

    @Test
    fun `downloads, lists and deletes`() {
        val s = store(); val seen = ArrayList<Long>()
        s.download("E10_N45", {}) { done, total -> seen += done * 100 / total }
        assertContentEquals(content, file.readBytes()); assertEquals(100L, seen.last()); assertEquals(seen.sorted(), seen)
        File(dir, "notes.txt").writeText("x"); File(dir, "bad.rd5").writeText("x")
        assertEquals(listOf("E10_N45"), s.list().map { it.name })
        s.delete("E10_N45"); assertTrue(s.list().isEmpty())
    }

    @Test
    fun `an interrupted download continues, a stopped one can be thrown away`() {
        val s = store(); var blocks = 0
        assertFailsWith<DownloadEnded> { s.download("E10_N45", { if (++blocks > 3) throw DownloadEnded("stopped") }) { _, _ -> } }
        val part = File(dir, "E10_N45.rd5.part"); val have = part.length()
        assertTrue(have in 1 until content.size); assertTrue(s.list().isEmpty(), "a partial file is no routing file")
        s.download("E10_N45", {}) { _, _ -> }
        assertEquals("bytes=$have-", ranges.last()); assertContentEquals(content, file.readBytes())

        blocks = 0
        assertFailsWith<DownloadEnded> { s.download("E10_N45", { if (++blocks > 3) throw DownloadEnded("stopped") }) { _, _ -> } }
        s.discardPartial("E10_N45")
        assertEquals(listOf("E10_N45.rd5"), dir.list()!!.toList())
    }

    @Test
    fun `a complete partial file starts again instead of failing for ever`() {
        File(dir, "E10_N45.rd5.part").writeBytes(content)
        store().download("E10_N45", {}) { _, _ -> }
        assertContentEquals(content, file.readBytes()); assertEquals(listOf("bytes=${content.size}-", null), ranges)
    }

    @Test
    fun `a damaged download keeps the older file`() {
        store().download("E10_N45", {}) { _, _ -> }
        val old = content; content = Random(2).nextBytes(500_000); etag = "\"2\""
        val e = assertFailsWith<IOException> { store(verify = { "checksum" }).download("E10_N45", {}) { _, _ -> } }
        assertTrue("damaged" in e.message!!)
        assertContentEquals(old, file.readBytes()); assertEquals(listOf("E10_N45.rd5"), dir.list()!!.toList())
        store().download("E10_N45", {}) { _, _ -> }
        assertContentEquals(content, file.readBytes())
    }

    @Test
    fun `full storage, unknown files and bad names`() {
        assertTrue("storage" in assertFailsWith<IOException> { store(free = 1000).download("E10_N45", {}) { _, _ -> } }.message!!)
        assertTrue("no such file" in assertFailsWith<IOException> { store().download("E0_N0", {}) { _, _ -> } }.message!!)
        assertFailsWith<IllegalArgumentException> { store().download("../E10_N45", {}) { _, _ -> } }
    }
}
