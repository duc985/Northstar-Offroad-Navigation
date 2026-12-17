package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PoiEditTest {
    private fun pois(xml: String) = GpxParser.parse(xml.byteInputStream(), "x").waypoints

    @Test
    fun `name and symbol of one POI change, the others stay`() {
        var xml = PoiFile.append(null, "A", 46.1, 14.2, "first")
        xml = PoiFile.append(xml, "Same place", 46.1, 14.2, null)
        val all = pois(xml)
        val out = PoiFile.change(xml, all[1], all[1].copy(name = " Tom & <Co> ", sym = "Gas Station"))
        assertEquals(listOf(all[0], all[1].copy(name = "Tom & <Co>", sym = "Gas Station")), pois(out))
        // Symbol away again, name kept
        val w = pois(out)[1]
        val plain = PoiFile.change(out, w, w.copy(sym = null))
        assertFalse("<sym>" in plain)
        assertEquals("Tom & <Co>", pois(plain)[1].name)
        assertEquals(xml, PoiFile.change(xml, all[0], all[0]))
        assertFailsWith<IllegalArgumentException> { PoiFile.change(xml, all[0].copy(name = "other"), all[0]) }
    }

    @Test
    fun `files of other apps keep everything else`() {
        val xml = """<gpx version="1.1" xmlns:x="urn:x"><wpt lat="46" lon="14"/>
            <wpt lat="47" lon="15"><ele>500</ele><!-- <name>no</name> --><desc><![CDATA[a <sym>b</sym>]]></desc><link href="u"><text>t</text><type>web</type></link><type>T</type><extensions><x:name>N</x:name><name>E</name></extensions></wpt>
            <trk><name>T</name><trkseg><trkpt lat="46" lon="14"/><trkpt lat="46.01" lon="14"/></trkseg></trk></gpx>"""
        val all = pois(xml)
        var out = PoiFile.change(xml, all[1], all[1].copy(name = "New", sym = "Church"))
        assertContains(out, "<name>New</name><desc>")
        assertContains(out, "</link><sym>Church</sym><type>T</type>")
        assertContains(out, "<x:name>N</x:name><name>E</name>")
        assertContains(out, "<ele>500</ele><!-- <name>no</name> -->")
        out = PoiFile.change(out, all[0], all[0].copy(name = "Short"))
        assertEquals(listOf("Short", "New"), pois(out).map { it.name })
        assertEquals(1, GpxParser.parse(out.byteInputStream(), "x").tracks.size)
    }

    @Test
    fun `the last POI can go if tracks remain`() {
        val xml = """<gpx version="1.1"><wpt lat="46" lon="14"/><trk><trkseg><trkpt lat="46" lon="14"/><trkpt lat="46.01" lon="14"/></trkseg></trk></gpx>"""
        val out = PoiFile.remove(xml, pois(xml).single())
        assertTrue(pois(out).isEmpty())
    }

    @Test
    fun `every symbol is read back as the same kind, without a fixed color`() {
        for (k in PoiKind.entries) {
            assertEquals(k, PoiSymbols.kind(PoiSymbols.symOf(k)))
            assertEquals(null, PoiSymbols.namedColor(PoiSymbols.symOf(k)))
        }
    }

    @Test
    fun `POIs are shown and hidden one by one or all at once`() {
        val a = Waypoint(46.0, 14.0, "A", null); val b = Waypoint(47.0, 15.0, "B", null); val all = listOf(a, b)
        val f = "p.gpx#poi"
        var h = PoiVisibility.set(setOf("t.gpx#0"), f, all, a, false)
        assertFalse(PoiVisibility.isShown(h, f, a)); assertTrue(PoiVisibility.isShown(h, f, b))
        assertFalse(PoiVisibility.isShown(h, f, a.copy(name = "renamed", sym = "Church")))
        h = PoiVisibility.setAll(h, f, false)
        assertEquals(setOf("t.gpx#0", f), h)
        h = PoiVisibility.set(h, f, all, b, true)
        assertFalse(PoiVisibility.isShown(h, f, a)); assertTrue(PoiVisibility.isShown(h, f, b))
        h = PoiVisibility.set(h, f, all, a, true)
        assertEquals(setOf("t.gpx#0"), h)
        // Saved at the same place at different times: each has its own eye
        val m1 = a.copy(description = "Marked 15:43"); val m2 = a.copy(description = "Marked 15:56")
        h = PoiVisibility.set(emptySet(), f, listOf(m1, m2), m2, false)
        assertTrue(PoiVisibility.isShown(h, f, m1)); assertFalse(PoiVisibility.isShown(h, f, m2))
    }
}
