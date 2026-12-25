package app.northstar.core.download

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapZipHeaderTest {
    private fun map(vararg box: Double, magic: String = "mapsforge binary OSM") = ByteBuffer.allocate(200_000).apply {
        put(magic.toByteArray()); putInt(200); putInt(5); putLong(200_000); putLong(1)
        box.forEach { putInt((it * 1e6).toInt()) }
        put(Random(1).nextBytes(150_000))
    }.array()

    private fun zip(name: String, content: ByteArray) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write(content); it.closeEntry() }
    }.toByteArray().copyOf(MapZipHeader.BYTES)

    @Test
    fun `reads the area from the start of the archive`() {
        assertContentEquals(doubleArrayOf(46.3, 9.5, 49.0, 17.2), MapZipHeader.bounds(zip("Austria.map", map(46.3, 9.5, 49.0, 17.2))))
    }

    @Test
    fun `anything else is unknown`() {
        assertNull(MapZipHeader.bounds(ByteArray(0)))
        assertNull(MapZipHeader.bounds("<html>not found</html>".repeat(20).toByteArray()))
        assertNull(MapZipHeader.bounds(zip("readme.txt", map(46.3, 9.5, 49.0, 17.2))))
        assertNull(MapZipHeader.bounds(zip("a.map", map(46.3, 9.5, 49.0, 17.2, magic = "mapsforge binary XYZ"))))
        assertNull(MapZipHeader.bounds(zip("a.map", map(49.0, 9.5, 46.3, 17.2))), "south above north")
        assertNull(MapZipHeader.bounds(zip("a.map", map(-95.0, 9.5, 46.3, 17.2))))
    }

    @Test
    fun `damaged archives never do more than fail`() {
        val good = zip("Austria.map", map(46.3, 9.5, 49.0, 17.2)); val random = Random(2)
        repeat(20_000) {
            val bad = good.copyOf(if (it % 3 == 0) random.nextInt(200) else good.size)
            repeat(random.nextInt(1, 6)) { if (bad.isNotEmpty()) bad[random.nextInt(minOf(bad.size, 120))] = random.nextInt(256).toByte() }
            MapZipHeader.bounds(bad)?.let { b -> assertTrue(b[0] <= b[2] && b[1] <= b[3] && b.all { v -> v in -180.0..180.0 }) }
        }
    }
}
