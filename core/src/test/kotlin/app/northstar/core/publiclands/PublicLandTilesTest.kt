package app.northstar.core.publiclands

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PublicLandTilesTest {

    @Test
    fun `tile of a known place`() {
        // Moab, Utah at zoom 12 (checked against the OSM slippy map formula)
        assertEquals(801, PublicLandTiles.tileIndex(PublicLandTiles.mercX(-109.55), 12))
        assertEquals(1571, PublicLandTiles.tileIndex(PublicLandTiles.mercY(38.57), 12))
    }

    @Test
    fun `mercator round trip`() {
        for (lat in listOf(-60.0, 0.0, 38.57, 64.8)) assertEquals(lat, PublicLandTiles.lat(PublicLandTiles.mercY(lat)), 1e-9)
        for (lon in listOf(-179.0, -109.55, 0.0, 12.3)) assertEquals(lon, PublicLandTiles.lon(PublicLandTiles.mercX(lon)), 1e-9)
    }

    @Test
    fun `tile bounds in web mercator metres`() {
        val w = PublicLandTiles.HALF_WORLD
        val b0 = PublicLandTiles.bounds3857(0, 0, 0)
        assertEquals(-w, b0[0], 1e-6); assertEquals(-w, b0[1], 1e-6); assertEquals(w, b0[2], 1e-6); assertEquals(w, b0[3], 1e-6)
        // zoom 1, bottom right quarter
        val b = PublicLandTiles.bounds3857(1, 1, 1)
        assertEquals(0.0, b[0], 1e-6); assertEquals(-w, b[1], 1e-6); assertEquals(w, b[2], 1e-6); assertEquals(0.0, b[3], 1e-6)
    }

    @Test
    fun `range and count of a small area`() {
        val box = LatLonBox(38.5, -109.7, 38.7, -109.4)
        val r = PublicLandTiles.range(box, 12)
        assertTrue(r[0] <= r[2] && r[1] <= r[3])
        val n = PublicLandTiles.count(PublicLandLayer.MVUM, box)
        assertEquals(n, PublicLandTiles.tiles(PublicLandLayer.MVUM, box).count().toLong())
        assertTrue(n in 10..1000, "tiles: $n")
        // coarse zoom levels come first
        assertEquals(PublicLandLayer.MVUM.minZoom, PublicLandTiles.tiles(PublicLandLayer.MVUM, box).first().z)
    }

    @Test
    fun `source zoom scales up above the cached levels`() {
        assertNull(PublicLandTiles.sourceZoom(PublicLandLayer.SMA, 5))
        assertEquals(9, PublicLandTiles.sourceZoom(PublicLandLayer.SMA, 9))
        assertEquals(12, PublicLandTiles.sourceZoom(PublicLandLayer.SMA, 17))
    }

    @Test
    fun `urls`() {
        assertEquals(
            "https://gis.blm.gov/arcgis/rest/services/lands/BLM_Natl_SMA_Cached_without_PriUnk/MapServer/tile/12/1571/801",
            PublicLandLayer.SMA.url(12, 801, 1571),
        )
        val u = PublicLandLayer.MVUM.url(1, 1, 1)
        assertTrue(u.startsWith("https://apps.fs.usda.gov/arcx/rest/services/EDW/EDW_MVUM_02/MapServer/export?"))
        assertTrue("bbox=0.000,-20037508.343,20037508.343,0.000&" in u, u)
        assertTrue("size=512,512&dpi=192&" in u, u)
        assertTrue("layers=show:1,2" in u)
    }

    @Test
    fun `only areas in the US`() {
        assertTrue(PublicLandTiles.touchesUs(LatLonBox(38.5, -109.7, 38.7, -109.4)))
        assertTrue(PublicLandTiles.touchesUs(LatLonBox(61.0, -150.0, 61.5, -149.0))) // Alaska
        assertFalse(PublicLandTiles.touchesUs(LatLonBox(47.0, 9.0, 48.0, 10.0))) // Europe
    }

    @Test
    fun `size of an area`() {
        val s = PublicLandTiles.sizeMeters(LatLonBox(38.0, -110.0, 39.0, -109.0))
        assertEquals(111_320.0, s[1], 1.0)
        assertEquals(87_120.0, s[0], 50.0)
    }

    @Test
    fun `layer keys are stable`() {
        assertEquals(PublicLandLayer.MVUM, PublicLandLayer.byKey("mvum"))
        assertEquals(PublicLandLayer.SMA, PublicLandLayer.byKey("blm_sma"))
        assertNull(PublicLandLayer.byKey("x"))
    }
}
