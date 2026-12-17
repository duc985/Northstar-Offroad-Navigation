package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PoiSymbolsTest {

    @Test
    fun `garmin symbol names map to kinds`() {
        assertEquals(PoiKind.FUEL, PoiSymbols.kind("Gas Station"))
        assertEquals(PoiKind.CAMPING, PoiSymbols.kind("Campground"))
        assertEquals(PoiKind.FOOD, PoiSymbols.kind("Restaurant"))
        assertEquals(PoiKind.LODGING, PoiSymbols.kind("Lodging"))
        assertEquals(PoiKind.PARKING, PoiSymbols.kind("Parking Area"))
        assertEquals(PoiKind.SCENIC, PoiSymbols.kind("Scenic Area"))
        assertEquals(PoiKind.WATER, PoiSymbols.kind("Drinking Water"))
        assertEquals(PoiKind.REPAIR, PoiSymbols.kind("Car Repair"))
        assertEquals(PoiKind.DANGER, PoiSymbols.kind("Skull and Crossbones"))
        assertEquals(PoiKind.FLAG, PoiSymbols.kind("Flag, Blue"))
        assertEquals(PoiKind.DEFAULT, PoiSymbols.kind("Waypoint"))
        assertEquals(PoiKind.DEFAULT, PoiSymbols.kind(null))
    }

    @Test
    fun `colors in symbol names`() {
        assertEquals(0xFF1976D2.toInt(), PoiSymbols.namedColor("Flag, Blue"))
        assertEquals(0xFFD32F2F.toInt(), PoiSymbols.namedColor("Pin, Red"))
        assertNull(PoiSymbols.namedColor("Gas Station"))
        assertNull(PoiSymbols.namedColor(null))
    }

    @Test
    fun `parser reads the symbol`() {
        val gpx = """<gpx><wpt lat="51.6" lon="5.3"><name>A</name><sym>Gas Station</sym></wpt></gpx>"""
        val file = GpxParser.parse(gpx.byteInputStream(), "t")
        assertEquals("Gas Station", file.waypoints.single().sym)
    }
}
