package app.northstar.core.fixtures

import app.northstar.core.overlay.LineMask
import app.northstar.core.overlay.OverlayKind
import app.northstar.core.overlay.OverlayPack
import app.northstar.core.overlay.OverlayTile
import app.northstar.core.overlay.TrackStretches
import app.northstar.core.publiclands.LatLonBox
import app.northstar.core.publiclands.TileKey
import java.util.BitSet
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Green dots on tracks, from the tiles the pack builder draws to the places of the dots. */
class TrackDotsFixtureTest {
    private val track = Fixtures.loop()
    private val tiles = Fixtures.bywayTiles()
    private val pack = OverlayPack(
        "fixture", "Fixture", "Atlantic", OverlayKind.RIGHTS, 8, 14, 512, 1, "0".repeat(64), LatLonBox(9.0, -31.0, 11.0, -29.0),
        "made up", "2026", "none", "none", 0xFFAEEA00.toInt(), "BOAT", "",
    )
    private var reads = 0

    private fun mask(keys: Set<TileKey> = tiles.keys) = LineMask(pack, keys) { key ->
        reads++
        val img = ImageIO.read(tiles.getValue(key).inputStream())
        BitSet().apply { for (y in 0 until 512) for (x in 0 until 512) if (LineMask.isLine(img.getRGB(x, y))) set(y * 512 + x) }
    }

    @Test
    fun `the tiles pass the check of the app`() = tiles.forEach { (k, png) -> assertTrue(OverlayTile.isValid(png, pack.tilePx), "$k") }

    @Test
    fun `dots on open byways only`() {
        val found = TrackStretches.find(track, mask()::covers)
        // Not there: the byway that only crosses (1120 m), the closed one (3600–5400 m), the bridleway (5600–6400 m).
        // The gap of 40 m is closed, the one of 200 m is not. Lines are about 30 m wide to each side, so stretches start earlier.
        val expected = listOf(170 to 930, 1270 to 1530, 1670 to 1930, 2070 to 3430)
        assertEquals(expected.size, found.size, "$found")
        for ((s, e) in found.zip(expected)) assertTrue(abs(s.startM - e.first) <= 20 && abs(s.endM - e.second) <= 20, "$s, expected $e")

        val dots = TrackStretches.dots(track, found, 100.0).size / 2
        assertEquals(28, dots) // 200…900, 1300…1500, 1700…1900, 2100…3400
    }

    @Test
    fun `a missing tile means no line there, and tiles are read once`() {
        assertFalse(mask(emptySet()).covers(track.points[20].lat, track.points[20].lon))
        reads = 0
        TrackStretches.find(track, mask()::covers)
        assertEquals(tiles.size, reads)
    }
}
