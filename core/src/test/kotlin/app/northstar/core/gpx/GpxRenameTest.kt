package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class GpxRenameTest {

    private fun parse(xml: String) = GpxParser.parse(xml.byteInputStream(), "fallback")
    private val pts = """<trkseg><trkpt lat="46.0" lon="14.0"/><trkpt lat="46.01" lon="14.0"/></trkseg>"""

    @Test
    fun `single track file without metadata gets both names`() {
        val xml = """<?xml version="1.0"?><gpx version="1.1" creator="x"><trk><name>Old</name>$pts</trk></gpx>"""
        val g = parse(GpxRename.rename(xml, "Alps & more"))
        assertEquals("Alps & more", g.name)
        assertEquals("Alps & more", g.tracks.single().name)
    }

    @Test
    fun `metadata name is replaced, author name untouched`() {
        val xml = """<gpx version="1.1"><metadata><name>Old</name><author><name>Me</name></author></metadata><trk>$pts</trk></gpx>"""
        val out = GpxRename.rename(xml, "New")
        assertEquals("New", parse(out).name)
        assertEquals("New", parse(out).tracks.single().name)
        assertEquals(true, out.contains("<author><name>Me</name></author>"))
    }

    @Test
    fun `metadata without name and several tracks`() {
        val xml = """<gpx version="1.1"><metadata><author><name>Me</name></author></metadata><trk><name>A</name>$pts</trk><trk><name>B</name>$pts</trk></gpx>"""
        val g = parse(GpxRename.rename(xml, "Days"))
        assertEquals("Days", g.name)
        assertEquals(listOf("A", "B"), g.tracks.map { it.name })
    }

    @Test
    fun `poi file and gpx 1_0 file`() {
        val poi = """<gpx version="1.1"><metadata/><wpt lat="46" lon="14"><name>Fuel</name></wpt></gpx>"""
        val g = parse(GpxRename.rename(poi, "Stations"))
        assertEquals("Stations", g.name); assertEquals("Fuel", g.waypoints.single().name)
        val v10 = """<gpx version="1.0"><name>Old</name><trk><name>T</name>$pts</trk></gpx>"""
        assertEquals("New", parse(GpxRename.rename(v10, "New")).name)
    }

    @Test
    fun `not gpx or empty name fails`() {
        assertFailsWith<IllegalArgumentException> { GpxRename.rename("<kml/>", "x") }
        assertFailsWith<IllegalArgumentException> { GpxRename.rename("<gpx/>", "  ") }
        assertNull(parse("""<gpx version="1.1"><trk>$pts</trk></gpx>""").name)
    }
}
