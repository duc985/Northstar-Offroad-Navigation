package app.northstar.core.overlay

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OverlayPackTest {
    private val sha = "ab".repeat(32)
    private val good = """{"version":1,"packs":[{"key":"uk-hampshire","title":"UK byways","region":"Hampshire","kind":"rights",
        "minZoom":8,"maxZoom":14,"tilePx":512,"bytes":1234,"sha256":"$sha","bounds":[50.7,-1.96,51.4,-0.73],
        "source":"Hampshire County Council","dataDate":"August 2025","license":"OGL v3","attribution":"Contains …",
        "color":"#AEEA00","lineLabel":"BOAT"}],"updated":"2026-12-23"}"""

    @Test
    fun `reads a pack`() {
        val p = OverlayManifest.parse(good).packs.single()
        assertEquals("uk-hampshire", p.key)
        assertEquals(OverlayKind.RIGHTS, p.kind)
        assertEquals(0xFFAEEA00.toInt(), p.color)
        assertEquals("2026-12-23", OverlayManifest.parse(good).updated)
        assertEquals("", p.note)
        assertEquals("Closed routes left out", OverlayManifest.parse(good.replace("\"lineLabel\"", "\"note\":\"Closed routes left out\",\"lineLabel\"")).packs.single().note)
        assertNull(p.sourceZoom(7)); assertEquals(12, p.sourceZoom(12)); assertEquals(14, p.sourceZoom(18))
    }

    @Test
    fun `rejects values that make no sense`() {
        for ((from, to) in listOf(
            "uk-hampshire" to "../evil", "\"rights\"" to "\"allowed\"", "\"maxZoom\":14" to "\"maxZoom\":7",
            "\"bytes\":1234" to "\"bytes\":1e30", sha to "xyz", "[50.7,-1.96,51.4,-0.73]" to "[51.4,-1.96,50.7,-0.73]",
            "#AEEA00" to "green", "\"version\":1" to "\"version\":2", "\"tilePx\":512" to "\"tilePx\":100000",
            "2026-12-23" to "tomorrow", "\"lineLabel\"" to "\"note\":7,\"lineLabel\"", "\"attribution\":\"Contains …\"," to "",
        )) {
            assertTrue(from in good, from)
            assertFailsWith<IllegalArgumentException>(to) { OverlayManifest.parse(good.replace(from, to)) }
        }
    }

    @Test
    fun `mutated manifests are read or rejected, never crash`() {
        val n = System.getProperty("fuzz.iterations")?.toIntOrNull() ?: 300
        for (i in 0 until n) {
            val r = Random(i); val s = StringBuilder(good)
            repeat(1 + r.nextInt(4)) {
                val at = r.nextInt(s.length)
                when (r.nextInt(3)) {
                    0 -> s.setCharAt(at, r.nextInt(32, 127).toChar())
                    1 -> s.delete(at, minOf(s.length, at + 1 + r.nextInt(20)))
                    else -> s.insert(at, listOf("[", "{", "null", "-1e999", "\"").random(r))
                }
            }
            try { OverlayManifest.parse(s.toString()) } catch (e: IllegalArgumentException) { /* rejected: fine */ }
        }
    }

    @Test
    fun `only png tiles of the expected size`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52, 0, 0, 2, 0, 0, 0, 2, 0) + ByteArray(40)
        assertTrue(OverlayTile.isValid(png, 512))
        assertFalse(OverlayTile.isValid(png, 256))
        assertFalse(OverlayTile.isValid(png.copyOf(20), 512))
        assertFalse(OverlayTile.isValid(ByteArray(100), 512))
        // claims 0x7F000200 pixels in width
        assertFalse(OverlayTile.isValid(png.copyOf().also { it[16] = 0x7F }, 512))
    }

    @Test
    fun `credits say common sentences once and keep all others`() {
        val a = OverlayManifest.parse(good).packs.single().copy(note = "Closed routes are left out.", attribution = "Data by A. Contains public data.")
        val b = a.copy(region = "Wales", source = "18 councils", attribution = "Data by B, see www.b.org. Contains public data.", note = "Closed routes are left out. No data for Cardiff.")
        assertEquals(
            listOf(
                "Closed routes are left out. Contains public data. License: OGL v3.",
                "Hampshire: Hampshire County Council, data of August 2025. Data by A.",
                "Wales: 18 councils, data of August 2025. No data for Cardiff. Data by B, see www.b.org.",
            ),
            OverlayCredits.paragraphs(listOf(a, b)),
        )
        assertEquals(1, OverlayCredits.paragraphs(listOf(a)).size)
    }

    @Test
    fun `a rotated screen needs only the margin its corners reach`() {
        assertEquals(0f to 0f, rotationMargins(1200f, 800f, 0f))
        val (x90, y90) = rotationMargins(1200f, 800f, 90f)
        assertEquals(0f, x90, 0.5f); assertEquals(200f, y90, 0.5f)
        for (deg in 0..360 step 5) {
            val (x, y) = rotationMargins(1200f, 800f, deg.toFloat())
            assertTrue(x in 0f..122f && y in 0f..322f, "$deg: $x $y") // never beyond the diagonal (1442)
        }
    }
}
