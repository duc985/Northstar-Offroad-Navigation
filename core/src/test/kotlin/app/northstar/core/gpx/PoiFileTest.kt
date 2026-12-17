package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PoiFileTest {
    private fun parse(xml: String) = GpxParser.parse(xml.byteInputStream(), "x")

    @Test
    fun `new file then appended waypoints`() {
        val one = PoiFile.append(null, "Café <Zur Post>", 46.1, 14.2, "Café")
        val g1 = parse(one)
        assertEquals(PoiFile.NAME, g1.name)
        assertEquals("Café <Zur Post>", g1.waypoints.single().name)
        val two = parse(PoiFile.append(one, "Fuel", 46.2, 14.3, null))
        assertEquals(listOf("Café <Zur Post>", "Fuel"), two.waypoints.map { it.name })
        assertEquals(46.2, two.waypoints[1].lat, 1e-9)
    }

    @Test
    fun `one waypoint is removed, the rest of the file stays`() {
        var xml = PoiFile.append(null, "A & B", 46.1, 14.2, "first")
        xml = PoiFile.append(xml, "Same place", 46.1, 14.2, null)
        xml = PoiFile.append(xml, "C", 46.3, 14.4, null)
        val all = parse(xml).waypoints
        assertEquals(listOf("A & B", "C"), parse(PoiFile.remove(xml, all[1])).waypoints.map { it.name })
        assertEquals(listOf("Same place", "C"), parse(PoiFile.remove(xml, all[0])).waypoints.map { it.name })
        val short = """<gpx version="1.1"><wpt lat="46" lon="14"/><wpt lat="47" lon="15"><name>X</name></wpt></gpx>"""
        assertEquals("X", parse(PoiFile.remove(short, parse(short).waypoints[0])).waypoints.single().name)
        assertFailsWith<IllegalArgumentException> { PoiFile.remove(xml, all[2].copy(name = "other")) }
        val one = PoiFile.append(null, "Only", 46.1, 14.2, null)
        assertFailsWith<IllegalArgumentException> { PoiFile.remove(one, parse(one).waypoints[0]) }
    }

    @Test
    fun `waypoints go before tracks, bad input fails`() {
        val xml = """<gpx version="1.1"><trk><name>T</name><trkseg><trkpt lat="46" lon="14"/><trkpt lat="46.01" lon="14"/></trkseg></trk></gpx>"""
        val out = PoiFile.append(xml, "P", 46.0, 14.0, null)
        assert(out.indexOf("<wpt") < out.indexOf("<trk"))
        assertEquals(1, parse(out).tracks.size)
        assertFailsWith<IllegalArgumentException> { PoiFile.append("<kml/>", "P", 1.0, 1.0, null) }
        assertFailsWith<IllegalArgumentException> { PoiFile.append(null, "P", 91.0, 1.0, null) }
    }
}
