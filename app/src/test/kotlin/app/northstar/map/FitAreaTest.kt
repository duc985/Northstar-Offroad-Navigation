package app.northstar.map

import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.util.MercatorProjection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FitAreaTest {
    private val tile = 256

    /** Upper and lower edge of [box] on a screen of [height] pixels. */
    private fun edges(box: BoundingBox, height: Int, bottom: Int): Pair<Double, Double> {
        val p = fitArea(box, 1920, height, margin = 30, bottom = bottom, tileSize = tile)
        val size = MercatorProjection.getMapSize(p.zoomLevel, tile)
        fun y(lat: Double) = MercatorProjection.latitudeToPixelY(lat, size) - MercatorProjection.latitudeToPixelY(p.latLong.latitude, size) + height / 2.0
        return y(box.maxLatitude) to y(box.minLatitude)
    }

    @Test fun `the whole area stays above the button, whatever its size`() {
        for (d in listOf(0.01, 0.04, 0.07, 0.3, 2.0, 6.0)) {
            val (top, low) = edges(BoundingBox(40.0, -40.0, 40.0 + d, -39.99), 1080, bottom = 150)
            assertTrue(top >= 29.9, "$d: top at $top")
            assertTrue(low <= 1080 - 150 - 29.9, "$d: lower edge at $low")
        }
    }

    @Test fun `without a button the area is in the middle`() {
        val (top, low) = edges(BoundingBox(40.0, -40.0, 44.0, -39.0), 1080, bottom = 0)
        assertEquals(1080.0, top + low, 0.01)
    }

    @Test fun `a single point and a tiny view work`() {
        val p = fitArea(BoundingBox(40.0, -40.0, 40.0, -40.0), 10, 10, margin = 30, bottom = 150, tileSize = tile)
        assertEquals(16, p.zoomLevel.toInt())
    }
}
