package app.northstar.core.dem

import app.northstar.core.download.TerrainTiles
import app.northstar.core.download.Usgs3dep
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeoTiffDemTest {
    /** 0.1° pixels, one pixel of margin around the tile N46E013, pixel centers exactly on the 11 × 11 posts. */
    private fun grid(compression: Int = 5, predictor: Int = 3, little: Boolean = true, block: Int = 4, h: (Int, Int) -> Float = { x, y -> 100f * x + y }) =
        TestTiff.write(13, 13, h, lon0 = 13 - 0.15, lat0 = 47 + 0.15, pixel = 0.1, block = block, compression = compression, predictor = predictor, little = little)

    private fun hgt(tiff: ByteArray, south: Int = 46, west: Int = 13, posts: Int = 11): Pair<ShortArray, Double> {
        val out = ByteArrayOutputStream()
        val share = GeoTiffDem.open(ByteArraySource(tiff)).toHgt(south, west, out, posts)
        val b = out.toByteArray()
        assertEquals(posts * posts * 2, b.size)
        return ShortArray(posts * posts) { ((b[2 * it].toInt() shl 8) or (b[2 * it + 1].toInt() and 0xFF)).toShort() } to share
    }

    @Test
    fun `posts take the pixel at their position, rows from north to south`() {
        for ((compression, predictor, little) in listOf(Triple(5, 3, true), Triple(8, 3, false), Triple(1, 1, true), Triple(5, 1, false), Triple(8, 1, true))) {
            val (h, share) = hgt(grid(compression, predictor, little))
            assertEquals(1.0, share)
            for (r in 0 until 11) for (c in 0 until 11) {
                assertEquals((100 * (c + 1) + (r + 1)).toShort(), h[r * 11 + c], "compression $compression predictor $predictor at $r/$c")
            }
        }
    }

    @Test
    fun `between pixels the height is interpolated (3DEP's half-pixel offset)`() {
        // Pixel corners on the posts: every post lies between four pixel centers
        val tiff = TestTiff.write(12, 12, { x, y -> 100f * x + 10f * y }, lon0 = 13 - 0.1, lat0 = 47 + 0.1, pixel = 0.1)
        val (h, _) = hgt(tiff)
        // post (0,0) between pixels x 0..1, y 0..1 → 100·0.5 + 10·0.5
        assertEquals(55, h[0].toInt())
        assertEquals(100 * 5 + 50 + 10 * 4 + 5, h[4 * 11 + 5].toInt())
    }

    @Test
    fun `no data becomes the hgt void and lowers the share`() {
        val tiff = grid { x, y -> if (x == 1 && y == 1) -999999f else if (x == 2 && y == 1) Float.NaN else 500f }
        val (h, share) = hgt(tiff)
        assertEquals(GeoTiffDem.VOID.toShort(), h[0])
        assertEquals(GeoTiffDem.VOID.toShort(), h[1])
        assertEquals(500, h[2].toInt())
        assertEquals(119.0 / 121, share, 1e-9)
    }

    @Test
    fun `a tile outside the image is all void`() {
        val (h, share) = hgt(grid(), south = 40, west = 13)
        assertEquals(0.0, share)
        assertTrue(h.all { it.toInt() == GeoTiffDem.VOID })
    }

    @Test
    fun `heights are rounded and clamped to the hgt range`() {
        val (h, _) = hgt(grid { _, _ -> 1234.6f })
        assertEquals(1235, h[0].toInt())
    }

    @Test
    fun `LZW decodes what the encoder wrote, across table resets`() {
        val r = Random(7)
        for (n in listOf(1, 2, 300, 5_000, 200_000)) {
            val data = ByteArray(n) { if (r.nextInt(4) == 0) r.nextInt(256).toByte() else (it / 50).toByte() }
            assertContentEquals(data, GeoTiffDem.lzw(TestTiff.lzw(data), n), "n = $n")
        }
        assertFailsWith<GeoTiffException> { GeoTiffDem.lzw(TestTiff.lzw(ByteArray(100)), 101) }
    }

    @Test
    fun `files that are no elevation GeoTIFF are rejected`() {
        assertFailsWith<GeoTiffException> { GeoTiffDem.open(ByteArraySource(ByteArray(10))) }
        assertFailsWith<GeoTiffException> { GeoTiffDem.open(ByteArraySource("<html>not found</html>".toByteArray())) }
        val ok = grid()
        // BigTIFF
        assertFailsWith<GeoTiffException> { GeoTiffDem.open(ByteArraySource(ok.copyOf().also { it[2] = 43 })) }
    }

    @Test
    fun `3DEP names tiles by their north-west corner`() {
        assertEquals(Usgs3dep.BASE_URL + "n40w106/USGS_1_n40w106.tif", Usgs3dep.url("N39W106"))
        assertEquals(Usgs3dep.BASE_URL + "n65w148/USGS_1_n65w148.tif", Usgs3dep.url("N64W148"))
        assertEquals(Usgs3dep.BASE_URL + "n52e178/USGS_1_n52e178.tif", Usgs3dep.url("N51E178"))
        assertTrue(Usgs3dep.covers("N39W106"))   // Colorado
        assertTrue(Usgs3dep.covers("N64W148"))   // Alaska
        assertTrue(Usgs3dep.covers("N19W156"))   // Hawaii
        assertFalse(Usgs3dep.covers("N46E013"))  // Alps
        assertFalse(Usgs3dep.covers("N60W100"))  // Canada
        assertFalse(Usgs3dep.covers("bad"))
        assertNull(Usgs3dep.corner("N95W106"))
        // Alaska beyond SRTM's 60°N; nothing for the Alps
        assertEquals(listOf("N64W148", "N64W147", "N65W148", "N65W147"), Usgs3dep.tilesBeyondSrtm(64.2, -147.9, 65.5, -146.1))
        assertEquals(emptyList(), Usgs3dep.tilesBeyondSrtm(46.0, 13.0, 47.0, 14.0))
    }

    /** A real 3DEP tile, if one lies in testdata/dem (not in the repository): converts and gives plausible heights. */
    @Test
    fun `a real 3DEP tile converts`() {
        val dir = File(System.getProperty("northstar.testdata") ?: return, "dem")
        val tif = dir.listFiles { f -> f.name.startsWith("USGS_1_") && f.name.endsWith(".tif") }?.firstOrNull() ?: return
        val name = tif.name.removePrefix("USGS_1_").removeSuffix(".tif") // n40w106
        val south = name.substring(1, 3).toInt() - 1
        val west = -name.substring(4, 7).toInt()
        val t0 = System.currentTimeMillis()
        val out = ByteArrayOutputStream()
        val share = FileSource(tif).use { GeoTiffDem.open(it).toHgt(south, west, out) }
        println("${tif.name}: ${out.size()} bytes, ${"%.4f".format(share)} with data, ${System.currentTimeMillis() - t0} ms")
        assertEquals(3601 * 3601 * 2, out.size())
        assertTrue(share > 0.9)
        File(dir, "out-$name.hgt").writeBytes(out.toByteArray())
    }
}

class TerrainTilesTest {
    private val colorado = doubleArrayOf(39.2, -106.5, 40.4, -105.2)

    @Test
    fun `3DEP only changes what is missing when switched on`() {
        val tiles = TerrainTiles.forBounds(colorado, usgs = true)
        assertEquals(listOf("N39W107", "N39W106", "N40W107", "N40W106"), tiles)
        val have = tiles.toSet() // all there from SRTM
        assertEquals(emptyList(), TerrainTiles.missing(tiles, have, emptySet(), usgs = false))
        assertEquals(tiles, TerrainTiles.missing(tiles, have, emptySet(), usgs = true))
        assertEquals(listOf("N40W106"), TerrainTiles.missing(tiles, have, setOf("N39W107", "N39W106", "N40W107"), usgs = true))
        assertEquals(4 * 60_000_000L, TerrainTiles.estimateBytes(tiles, usgs = true))
        assertEquals(4 * 9_000_000L, TerrainTiles.estimateBytes(tiles, usgs = false))
    }

    @Test
    fun `Alaska north of 60 degrees only with 3DEP, the Alps never`() {
        val fairbanks = doubleArrayOf(64.5, -148.0, 65.2, -147.2)
        assertEquals(emptyList(), TerrainTiles.forBounds(fairbanks, usgs = false))
        assertEquals(listOf("N64W148", "N65W148"), TerrainTiles.forBounds(fairbanks, usgs = true))
        val alps = doubleArrayOf(46.2, 13.1, 46.8, 13.9)
        assertEquals(listOf("N46E013"), TerrainTiles.missing(listOf("N46E013"), emptySet(), emptySet(), usgs = true))
        assertEquals(9_000_000L, TerrainTiles.estimateBytes(TerrainTiles.forBounds(alps, true), usgs = true))
    }
}
