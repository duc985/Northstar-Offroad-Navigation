package app.northstar.core.route

import app.northstar.core.GeoPoint
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoutingTilesTest {
    private val shipped = RoutingRegions.parse(File("../modules/brouter/src/main/assets/brouter/regions.txt").readText())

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
    fun `tiles of an area and along a line`() {
        assertEquals(listOf("E5_N45", "E10_N45"), RoutingTiles.inArea(47.0, 9.0, 48.0, 11.0))
        assertTrue(RoutingTiles.inArea(Double.NaN, 0.0, 1.0, 1.0).isEmpty())
        assertEquals(listOf("E10_N45"), RoutingTiles.along(GeoPoint(47.0, 11.0), GeoPoint(47.0, 11.0)))
        assertEquals(listOf("E10_N45", "E10_N50", "E5_N50"), RoutingTiles.along(GeoPoint(48.1, 11.5), GeoPoint(53.5, 9.9)))
    }

    @Test
    fun `files of a map`() {
        val r = shipped
        // The box around Germany reaches 5 degrees further north and east than any road there
        assertEquals(setOf("E10_N45", "E10_N50", "E5_N45", "E5_N50"), r.forMap("Germany", doubleArrayOf(47.2, 5.8, 55.1, 15.1)).toSet())
        assertEquals(setOf("E10_N45", "E15_N45", "E5_N45"), r.forMap("Austria", doubleArrayOf(46.3, 9.4, 49.1, 17.2)).toSet())
        // A country and a US state of the same name
        assertEquals(setOf("E40_N40", "E45_N40"), r.forMap("Georgia", doubleArrayOf(41.0, 39.9, 43.7, 46.8)).toSet())
        assertEquals(setOf("W85_N30", "W90_N30"), r.forMap("Georgia", doubleArrayOf(30.3, -85.7, 35.1, -80.8)).toSet())
        // No country: everything in the box that exists
        assertEquals(setOf("E10_N45", "E5_N45"), r.forMap("Alps", doubleArrayOf(45.5, 6.0, 48.0, 14.0)).toSet())
        // Thueringen's map reaches 2 km into the files south of it: not worth 330 MB. A tiny map keeps its file.
        assertEquals(setOf("E10_N50", "E5_N50"), r.forMap("Thueringen", doubleArrayOf(49.98, 9.32, 51.81, 13.23)).toSet())
        assertEquals(listOf("E10_N50"), r.forMap("Berlin", doubleArrayOf(52.45, 13.3, 52.55, 13.5)))
        assertTrue(r.forMap("Atlantic", doubleArrayOf(10.0, -29.0, 11.0, -28.0)).isEmpty())
    }

    @Test
    fun `the shipped list is complete`() {
        val r = shipped
        assertTrue(r.regions.size > 250)
        for (region in r.regions) for (t in region.tiles) { assertTrue(RoutingTiles.isName(t), "${region.name}: $t"); assertTrue(r.mb(t) > 0, t) }
        assertEquals(listOf("E10_N45", "E10_N50", "E5_N45", "E5_N50"), r.regions.single { it.name == "Germany" }.tiles)
        assertTrue(r.regions.any { it.name == "USA: Utah" })
        assertFalse(r.exists("W30_N10"), "open sea")
    }

    @Test
    fun `missing file in BRouter's error`() {
        assertEquals("E5_N50", BRouterFormat.missingTile("datafile E5_N50.rd5 not found"))
        assertNull(BRouterFormat.missingTile("no track found"))
        assertTrue("E5_N50" in BRouterFormat.errorText("datafile E5_N50.rd5 not found"))
    }
}
