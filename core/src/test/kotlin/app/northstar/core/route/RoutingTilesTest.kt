package app.northstar.core.route

import app.northstar.core.GeoPoint
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoutingTilesTest {
    @Test
    fun `tile of a position in all four quarters and on the edges`() {
        assertEquals("E10_N45", RoutingTiles.of(GeoPoint(48.1, 11.5)))
        assertEquals("W5_N50", RoutingTiles.of(GeoPoint(52.0, -0.1)))
        assertEquals("W75_S45", RoutingTiles.of(GeoPoint(-41.0, -72.0)))
        assertEquals("E0_N50", RoutingTiles.of(GeoPoint(50.0, 0.0)))
        assertEquals("E175_N85", RoutingTiles.of(GeoPoint(90.0, 180.0)))
        assertEquals("W180_S90", RoutingTiles.of(GeoPoint(-90.0, -180.0)))
    }

    @Test
    fun `only real tile names pass`() {
        for (ok in listOf("E10_N45", "W180_S90", "E0_N0")) assertTrue(RoutingTiles.isName(ok), ok)
        for (bad in listOf("", "E10", "E11_N45", "../E10_N45", "E10_N45.rd5", "E185_N0", "E10_N95", "e10_n45", "E10_N45/..")) assertFalse(RoutingTiles.isName(bad), bad)
    }

    @Test
    fun `tiles of an area, but not of a continent`() {
        assertEquals(listOf("E5_N45", "E10_N45"), RoutingTiles.inArea(47.0, 9.0, 48.0, 11.0))
        assertTrue(RoutingTiles.inArea(30.0, -10.0, 60.0, 30.0).isEmpty())
        assertTrue(RoutingTiles.inArea(Double.NaN, 0.0, 1.0, 1.0).isEmpty())
        // The whole world, and a spot at 0/0
        assertTrue(RoutingTiles.inMercator(0.0, 0.0, 1.0, 1.0).isEmpty())
        assertEquals(listOf("E0_N0"), RoutingTiles.inMercator(0.501, 0.498, 0.502, 0.499))
    }

    @Test
    fun `areas in words`() {
        assertEquals("10–15° E, 45–50° N", RoutingTiles.area("E10_N45"))
        assertEquals("0–5° W, 50–55° N", RoutingTiles.area("W5_N50"))
        assertEquals("70–75° W, 40–45° S", RoutingTiles.area("W75_S45"))
    }

    @Test
    fun `the shipped list is complete`() {
        val r = RoutingRegions.parse(File("../modules/brouter/src/main/assets/brouter/regions.txt").readText())
        assertTrue(r.regions.size > 250)
        for (region in r.regions) for (t in region.tiles) { assertTrue(RoutingTiles.isName(t), "${region.name}: $t"); assertTrue(r.mb(t) > 0, t) }
        assertEquals(listOf("E10_N45", "E10_N50", "E5_N45", "E5_N50"), r.search("germany").first().tiles)
        assertTrue(r.search("utah").single().name == "USA: Utah")
        assertTrue("Germany" in r.places("E10_N50", 9))
        assertFalse(r.exists("W30_N10"), "open sea")
    }

    @Test
    fun `missing file in BRouter's error`() {
        assertEquals("E5_N50", BRouterFormat.missingTile("datafile E5_N50.rd5 not found"))
        assertNull(BRouterFormat.missingTile("no track found"))
        assertTrue("E5_N50" in BRouterFormat.errorText("datafile E5_N50.rd5 not found"))
    }
}
