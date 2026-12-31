package app.northstar.core.gpx

import app.northstar.core.fuzz.Mutator
import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GpxTextTest {
    private fun xml(encoding: String?) = "<?xml version=\"1.0\"${encoding?.let { " encoding=\"$it\"" }.orEmpty()}?>" +
        "<gpx version=\"1.1\"><wpt lat=\"46.0\" lon=\"14.0\"><name>Hütte</name></wpt></gpx>"

    private fun name(text: String) = GpxParser.parse(text.byteInputStream()).waypoints.single().name

    @Test
    fun `the stated encoding counts, the text says UTF-8 afterwards`() {
        for (e in listOf("ISO-8859-1", "windows-1252", "iso-8859-15")) {
            val text = GpxText.decode(xml(e).toByteArray(Charset.forName(e)))
            assertEquals(xml("UTF-8"), text, e)
            assertEquals("Hütte", name(text), e)
        }
    }

    @Test
    fun `UTF-8 stays as it is, stated or not`() {
        for (e in listOf(null, "UTF-8", "utf-8")) assertEquals(xml(e), GpxText.decode(xml(e).toByteArray()))
        assertEquals(xml("UTF-8"), GpxText.decode(("\uFEFF" + xml("UTF-8")).toByteArray()), "byte order mark")
    }

    @Test
    fun `UTF-16 is told by its byte order mark`() {
        assertEquals("Hütte", name(GpxText.decode(("\uFEFF" + xml("UTF-16")).toByteArray(Charsets.UTF_16LE))))
        assertEquals("Hütte", name(GpxText.decode(("\uFEFF" + xml("UTF-16")).toByteArray(Charsets.UTF_16BE))))
    }

    @Test
    fun `text that does not fit is refused`() {
        assertFailsWith<IllegalArgumentException> { GpxText.decode(xml("UTF-8").toByteArray(Charsets.ISO_8859_1)) }
        assertFailsWith<IllegalArgumentException> { GpxText.decode(xml(null).toByteArray(Charsets.ISO_8859_1)) }
        assertFailsWith<IllegalArgumentException> { GpxText.decode(xml("no-such-code").toByteArray()) }
    }

    @Test
    fun `broken files are refused or read, and what is read survives writing`() {
        val iterations = System.getProperty("fuzz.iterations")?.toIntOrNull() ?: 300
        val seeds = listOf(xml("ISO-8859-1").toByteArray(Charsets.ISO_8859_1), xml("UTF-8").toByteArray(), ("\uFEFF" + xml(null)).toByteArray(Charsets.UTF_16LE))
        var read = 0
        for (i in 0 until iterations) {
            val text = try { GpxText.decode(Mutator(i.toLong()).mutate(seeds[i % seeds.size])) } catch (_: IllegalArgumentException) { continue }
            read++
            assertEquals(text, GpxText.decode(text.toByteArray()).let { if (text.startsWith("\uFEFF")) "\uFEFF$it" else it }, "iteration $i")
        }
        assertTrue(read > 0)
    }
}
