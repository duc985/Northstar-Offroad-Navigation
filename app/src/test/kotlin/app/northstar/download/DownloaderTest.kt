package app.northstar.download

import app.northstar.core.download.DemTiles
import app.northstar.core.download.ResumableFetch
import app.northstar.core.download.Usgs3dep
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Downloads against a local HTTP server that behaves like the map mirror (ranges, ETag, If-Range). */
class DownloaderTest {
    @TempDir lateinit var tmp: File

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val base get() = "http://127.0.0.1:${server.address.port}"

    /** What the server serves at /map.zip. */
    @Volatile var content = Random(1).nextBytes(1_000_000)
    @Volatile var etag = "\"v1\""
    /** The first n requests break off after this many bytes. */
    @Volatile var breakAfter: Int? = null
    @Volatile var breaks = 0
    val requests = mutableListOf<Pair<String?, String?>>() // Range, If-Range
    val tiles = HashMap<String, ByteArray>()

    init {
        server.createContext("/map.zip") { ex ->
            if (refuse(ex)) return@createContext
            val range = ex.requestHeaders.getFirst("Range")
            val ifRange = ex.requestHeaders.getFirst("If-Range")
            synchronized(requests) { requests += range to ifRange }
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
            val partial = from != null && (ifRange == null || ifRange == etag)
            val body = if (partial) content.copyOfRange(from!!, content.size) else content
            ex.responseHeaders.add("ETag", etag)
            if (ex.requestMethod == "HEAD") { ex.responseHeaders.add("Content-Length", "${content.size}"); ex.sendResponseHeaders(200, -1); ex.close(); return@createContext }
            ex.sendResponseHeaders(if (partial) 206 else 200, body.size.toLong())
            ex.responseBody.use { out ->
                val cut = breakAfter
                if (cut != null && breaks > 0) { breaks--; out.write(body, 0, cut); out.flush(); ex.close(); return@use }
                out.write(body)
            }
        }
        server.createContext("/skadi/") { ex ->
            if (refuse(ex)) return@createContext
            val name = ex.requestURI.path.substringAfterLast('/').removeSuffix(".hgt.gz")
            val data = tiles[name]
            if (data == null) { ex.sendResponseHeaders(404, -1); ex.close(); return@createContext }
            ex.sendResponseHeaders(200, data.size.toLong())
            ex.responseBody.use { it.write(data) }
        }
        server.createContext("/usgs/") { ex ->
            if (refuse(ex)) return@createContext
            val name = ex.requestURI.path.substringAfterLast('/')
            val data = usgs[name]
            if (data == null) { ex.sendResponseHeaders(404, -1); ex.close(); return@createContext }
            ex.sendResponseHeaders(200, data.size.toLong())
            ex.responseBody.use { it.write(data) }
        }
        server.start()
    }

    /** The next [refusals] requests are answered with [refusal] (e.g. 503: server busy). */
    @Volatile var refusal = 503
    @Volatile var refusals = 0
    @Volatile var asked = 0
    private fun refuse(ex: com.sun.net.httpserver.HttpExchange): Boolean {
        asked++
        if (refusals <= 0) return false
        refusals--
        ex.sendResponseHeaders(refusal, -1); ex.close()
        return true
    }

    /** 3DEP GeoTIFFs by file name, e.g. USGS_1_n40w106.tif. */
    val usgs = HashMap<String, ByteArray>()

    @AfterEach fun stop() = server.stop(0)

    private fun downloader(check: () -> Unit = {}) = Downloader(
        open = { url, from -> Http.open(url.replace(DemTiles.BASE_URL, "$base/skadi/").replace(Usgs3dep.BASE_URL, "$base/usgs/"), from) },
        check = check, sleep = {}, freeBytes = { Long.MAX_VALUE },
    )

    @Test
    fun `a fresh download gets the whole file and reports progress`() {
        val file = File(tmp, "map.zip.part")
        var last = 0L
        downloader().fetchResumable("$base/map.zip", file, content.size.toLong()) { done, total -> last = done; assertEquals(content.size.toLong(), total) }
        assertContentEquals(content, file.readBytes())
        assertEquals(content.size.toLong(), last)
        assertFalse(File(file.path + ".version").exists(), "version marker removed when complete")
    }

    @Test
    fun `a partial file is continued with a range request of the same version`() {
        val file = File(tmp, "map.zip.part").apply { writeBytes(content.copyOf(300_000)) }
        File(file.path + ".version").writeText(etag)
        downloader().fetchResumable("$base/map.zip", file, content.size.toLong())
        assertContentEquals(content, file.readBytes())
        assertEquals("bytes=300000-" to etag, requests.single())
    }

    @Test
    fun `a changed file on the server is loaded again from the start`() {
        val file = File(tmp, "map.zip.part").apply { writeBytes(Random(2).nextBytes(300_000)) }
        File(file.path + ".version").writeText("\"old\"")
        downloader().fetchResumable("$base/map.zip", file, content.size.toLong())
        assertContentEquals(content, file.readBytes())
    }

    @Test
    fun `a different size than the catalog says is an error`() {
        val e = assertFailsWith<IllegalArgumentException> { downloader().fetchResumable("$base/map.zip", File(tmp, "p"), 999L) }
        assertTrue("changed on the server" in e.message!!)
    }

    @Test
    fun `a connection that breaks often still gets there`() {
        breakAfter = 50_000; breaks = 12
        val file = File(tmp, "map.zip.part")
        downloader().fetchResumable("$base/map.zip", file, content.size.toLong())
        assertContentEquals(content, file.readBytes())
        assertEquals(13, requests.size)
    }

    @Test
    fun `a broken connection is resumed where it broke`() {
        breakAfter = 200_000; breaks = 2
        val file = File(tmp, "map.zip.part")
        downloader().fetchResumable("$base/map.zip", file, content.size.toLong())
        assertContentEquals(content, file.readBytes())
        assertEquals(3, requests.size)
        assertEquals(null, requests[0].first)
        assertTrue(requests[1].first!!.startsWith("bytes="))
    }

    @Test
    fun `a connection that brings nothing gives up after a few attempts`() {
        breakAfter = 0; breaks = 100
        assertFailsWith<IOException> { downloader().fetchResumable("$base/map.zip", File(tmp, "p"), content.size.toLong()) }
        assertEquals(ResumableFetch.MAX_ATTEMPTS + 1, requests.size)
    }

    @Test
    fun `cancel and stop end the transfer at once, without retries`() {
        for (signal in listOf(Cancelled(), Stopped())) {
            requests.clear()
            var blocks = 0
            val file = File(tmp, "p-${signal.message}")
            val e = assertFailsWith<IOException> {
                downloader(check = { if (++blocks > 2) throw signal }).fetchResumable("$base/map.zip", file, content.size.toLong())
            }
            assertEquals(signal::class, e::class)
            assertEquals(1, requests.size)
            assertTrue(file.length() < content.size, "stopped before the end")
        }
    }

    @Test
    fun `a complete partial file needs no request`() {
        val file = File(tmp, "p").apply { writeBytes(content) }
        downloader().fetchResumable("$base/map.zip", file, content.size.toLong())
        assertTrue(requests.isEmpty())
    }

    private fun mapZip(vararg entries: Pair<String, ByteArray>) = File(tmp, "dl.zip").also { f ->
        ZipOutputStream(f.outputStream()).use { z -> for ((n, d) in entries) { z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
    }

    @Test
    fun `maps are unpacked by file name only, after the check`() {
        val maps = File(tmp, "maps").apply { mkdirs() }
        val zip = mapZip("Slovenia/../../Slovenia_oam.osm.map" to byteArrayOf(1, 2, 3), "readme.txt" to byteArrayOf(9))
        val checked = mutableListOf<String>()
        val names = downloader().unpackMaps(zip, maps) { checked += it.name }
        assertEquals(listOf("Slovenia_oam.osm.map"), names)
        assertEquals(listOf("Slovenia_oam.osm.map.tmp"), checked)
        assertEquals(listOf("Slovenia_oam.osm.map"), maps.list()!!.toList())
    }

    @Test
    fun `an unreadable map replaces nothing`() {
        val maps = File(tmp, "maps").apply { mkdirs() }
        File(maps, "A.map").writeText("old")
        val zip = mapZip("A.map" to byteArrayOf(1))
        assertFailsWith<IOException> { downloader().unpackMaps(zip, maps) { throw IllegalStateException("bad") } }
        assertEquals("old", File(maps, "A.map").readText())
        assertEquals(listOf("A.map"), maps.list()!!.toList(), "no temp file left")
    }

    @Test
    fun `an archive without a map fails`() {
        assertFailsWith<IllegalArgumentException> { downloader().unpackMaps(mapZip("a.txt" to byteArrayOf(1)), tmp) {} }
    }

    @Test
    fun `unpacking needs free space`() {
        val d = Downloader(check = {}, freeBytes = { 10L })
        assertFailsWith<NoStorage> { d.unpackMaps(mapZip("A.map" to byteArrayOf(1)), File(tmp, "m").apply { mkdirs() }) {} }
    }

    @Test
    fun `a busy server is asked again, a missing file is not`() {
        refusals = 3
        val file = File(tmp, "map.zip.part")
        downloader().fetchResumable("$base/map.zip", file, content.size.toLong())
        assertContentEquals(content, file.readBytes())
        assertEquals(4, asked)

        refusal = 429; refusals = 2; asked = 0
        assertEquals(content.size.toLong(), downloader().sizeOf("$base/map.zip"))
        assertEquals(3, asked)

        refusal = 404; refusals = 1; asked = 0
        assertFailsWith<IllegalArgumentException> { downloader().fetchResumable("$base/map.zip", File(tmp, "p"), content.size.toLong()) }
        assertEquals(1, asked)

        refusal = 500; refusals = 1000; asked = 0
        assertFailsWith<IOException> { downloader().fetchResumable("$base/map.zip", File(tmp, "p"), content.size.toLong()) }
        assertEquals(ResumableFetch.MAX_ATTEMPTS + 1, asked)
    }

    @Test
    fun `elevation tiles are asked for again too, until the rider cancels`() {
        tiles["N61E008"] = gz(ByteArray(1201 * 1201 * 2))
        refusals = 2
        assertTrue(downloader().fetchTile("N61E008", tmp))
        usgs["USGS_1_n40w106.tif"] = geoTiff(south = 39, west = -106, height = 5f)
        refusals = 2
        assertTrue(downloader().fetchUsgsTile("N39W106", tmp))

        refusals = 1000; asked = 0
        var checks = 0
        assertFailsWith<Cancelled> { downloader { if (++checks > 2) throw Cancelled() }.fetchTile("N61E008", tmp) }
        assertEquals(2, asked)
    }

    @Test
    fun `a damaged map is refused and replaces nothing`() {
        val maps = File(tmp, "maps").apply { mkdirs() }
        File(maps, "A.map").writeText("old")
        val zip = File(tmp, "stored.zip")
        val data = Random(3).nextBytes(10_000)
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("A.map").apply { method = ZipEntry.STORED; size = data.size.toLong(); crc = java.util.zip.CRC32().apply { update(data) }.value })
            z.write(data); z.closeEntry()
        }
        val bytes = zip.readBytes(); bytes[5_000] = (bytes[5_000] + 1).toByte(); zip.writeBytes(bytes)
        val e = assertFailsWith<IOException> { downloader().unpackMaps(zip, maps) {} }
        assertTrue("damaged" in e.message!!)
        assertFalse(Downloader.keepsDownload(e))
        assertEquals("old", File(maps, "A.map").readText())
        assertEquals(listOf("A.map"), maps.list()!!.toList())
    }

    @Test
    fun `an archive that unpacks to far more than a map is stopped`() {
        val maps = File(tmp, "maps").apply { mkdirs() }
        val zip = mapZip("A.map" to ByteArray(Downloader.MIN_UNPACK_LIMIT.toInt() + 1_000_000))
        assertFailsWith<IOException> { downloader().unpackMaps(zip, maps) {} }
        assertTrue(maps.list()!!.isEmpty())
    }

    @Test
    fun `storage that runs out while unpacking keeps the download`() {
        val maps = File(tmp, "maps").apply { mkdirs() }
        val zip = mapZip("A.map" to Random(4).nextBytes(18_000_000))
        var asks = 0
        val e = assertFailsWith<NoStorage> { Downloader(freeBytes = { if (++asks == 1) Long.MAX_VALUE else 0L }).unpackMaps(zip, maps) {} }
        assertTrue(Downloader.keepsDownload(e)); assertTrue(Downloader.keepsDownload(Stopped()))
        assertFalse(Downloader.keepsDownload(Cancelled()))
        assertTrue(maps.list()!!.isEmpty(), "no half map left")
        assertEquals(listOf("A.map"), downloader().unpackMaps(zip, maps) {}, "unpacked once there is space")
    }

    @Test
    fun `the space needed counts what is already loaded`() {
        assertEquals(250L, Downloader.neededBytes(100, 0))
        assertEquals(150L, Downloader.neededBytes(100, 100))
    }

    private fun gz(data: ByteArray) = ByteArrayOutputStream().also { GZIPOutputStream(it).use { z -> z.write(data) } }.toByteArray()

    @Test
    fun `an elevation tile is stored as a readable zip`() {
        val hgt = ByteArray(1201 * 1201 * 2) { (it % 7).toByte() }
        tiles["N46E013"] = gz(hgt)
        assertTrue(downloader().fetchTile("N46E013", tmp))
        ZipFile(File(tmp, "N46E013.zip")).use { z -> assertContentEquals(hgt, z.getInputStream(z.getEntry("N46E013.hgt")).readBytes()) }
    }

    @Test
    fun `tiles the server doesn't have are skipped, wrong sizes refused`() {
        assertFalse(downloader().fetchTile("N00W030", tmp))
        tiles["N46E014"] = gz(ByteArray(1000))
        assertFailsWith<IOException> { downloader().fetchTile("N46E014", tmp) }
        assertTrue(tmp.list()!!.isEmpty(), "nothing stored, no temp file")
    }

    @Test
    fun `responses are size limited and names made safe`() {
        assertContentEquals(byteArrayOf(1, 2), Http.readLimited(byteArrayOf(1, 2).inputStream(), 2))
        assertFailsWith<IllegalStateException> { Http.readLimited(ByteArray(3).inputStream(), 2) }
        assertEquals("a_b_..__c.zip", Downloader.safeName("a b/..\\:c.zip"))
    }

    // ---------------------------------------------------------------- USGS 3DEP

    @Test
    fun `a 3DEP tile is converted to hgt and replaces the SRTM tile`() {
        File(tmp, "N39W106.zip").writeText("srtm")
        usgs["USGS_1_n40w106.tif"] = geoTiff(south = 39, west = -106, height = 1234f)
        assertTrue(downloader().fetchUsgsTile("N39W106", tmp))
        assertFalse(File(tmp, "N39W106.zip").exists(), "SRTM tile removed")
        val stored = File(tmp, "usgs/N39W106.zip")
        ZipFile(stored).use { z ->
            val e = z.getEntry("N39W106.hgt")
            assertEquals(3601L * 3601 * 2, e.size)
            val b = z.getInputStream(e).use { it.readBytes() }
            assertEquals(1234, (b[0].toInt() shl 8) or (b[1].toInt() and 0xFF))
        }
        assertEquals(listOf("N39W106.zip"), File(tmp, "usgs").list()!!.toList(), "no leftovers")
    }

    @Test
    fun `no 3DEP data or an unreadable file leaves a marker and keeps SRTM`() {
        File(tmp, "N39W107.zip").writeText("srtm")
        assertFalse(downloader().fetchUsgsTile("N39W107", tmp))
        assertTrue(File(tmp, "usgs/N39W107.none").exists())
        assertTrue(File(tmp, "N39W107.zip").exists())

        usgs["USGS_1_n41w106.tif"] = "<html>broken</html>".toByteArray()
        assertFalse(downloader().fetchUsgsTile("N40W106", tmp))
        assertTrue(File(tmp, "usgs/N40W106.none").exists())
        assertEquals(setOf("N39W107.none", "N40W106.none"), File(tmp, "usgs").list()!!.toSet())
    }

    /** Minimal 3DEP-like GeoTIFF: 4 × 4 float pixels of 0.5° around the tile, one strip, uncompressed, big-endian. */
    private fun geoTiff(south: Int, west: Int, height: Float): ByteArray {
        val n = 4
        val pixels = java.nio.ByteBuffer.allocate(n * n * 4).apply { repeat(n * n) { putFloat(height) } }.array()
        val doubles = java.nio.ByteBuffer.allocate(9 * 8).apply {
            putDouble(0.5); putDouble(0.5); putDouble(0.0)
            putDouble(0.0); putDouble(0.0); putDouble(0.0); putDouble(west - 0.5); putDouble(south + 1.5); putDouble(0.0)
        }.array()
        val keys = shortArrayOf(1, 1, 0, 1, 1024, 0, 1, 2)
        // header 8, directory at 8 (2 + 12 × 12 + 4 bytes), then keys, doubles, pixels
        val tags = 12
        val extra = 8 + 2 + tags * 12 + 4
        val keysAt = extra; val doublesAt = keysAt + keys.size * 2; val pixelsAt = doublesAt + doubles.size
        val b = java.nio.ByteBuffer.allocate(pixelsAt + pixels.size)
        b.put("MM".toByteArray()); b.putShort(42); b.putInt(8); b.putShort(tags.toShort())
        fun short(tag: Int, v: Int) { b.putShort(tag.toShort()); b.putShort(3); b.putInt(1); b.putShort(v.toShort()); b.putShort(0) }
        fun long(tag: Int, v: Int) { b.putShort(tag.toShort()); b.putShort(4); b.putInt(1); b.putInt(v) }
        short(256, n); short(257, n); short(258, 32); short(259, 1); long(273, pixelsAt); short(277, 1); short(278, n)
        long(279, pixels.size); short(339, 3)
        b.putShort(33550.toShort()); b.putShort(12); b.putInt(3); b.putInt(doublesAt)
        b.putShort(33922.toShort()); b.putShort(12); b.putInt(6); b.putInt(doublesAt + 24)
        b.putShort(34735.toShort()); b.putShort(3); b.putInt(keys.size); b.putInt(keysAt)
        b.putInt(0)
        keys.forEach { b.putShort(it) }
        b.put(doubles); b.put(pixels)
        return b.array()
    }
}
