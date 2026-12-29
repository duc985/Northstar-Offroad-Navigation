package app.northstar.map

import org.mapsforge.core.model.LatLong
import org.mapsforge.core.util.MercatorProjection
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FollowCenterTest {
    private val tile = 256
    private val lat = 42.4
    private val lon = 2.5

    /** Where the position is on the screen (right, down) from the middle, on a map turned so that [upDeg] points up. */
    private fun onScreen(center: LatLong, upDeg: Double, zoom: Byte): Pair<Double, Double> {
        val size = MercatorProjection.getMapSize(zoom, tile)
        val dx = MercatorProjection.longitudeToPixelX(lon, size) - MercatorProjection.longitudeToPixelX(center.longitude, size)
        val dy = MercatorProjection.latitudeToPixelY(lat, size) - MercatorProjection.latitudeToPixelY(center.latitude, size)
        val r = Math.toRadians(-upDeg)
        return dx * cos(r) - dy * sin(r) to dx * sin(r) + dy * cos(r)
    }

    @Test fun `the position keeps its place at every zoom level and direction`() {
        for (up in listOf(0.0, 37.0, 90.0, 180.0, 291.0)) for (below in listOf(200.0, -120.0)) for (zoom in 8..20) {
            val (x, y) = onScreen(followCenter(lat, lon, up, below, zoom.toDouble(), tile), up, zoom.toByte())
            assertEquals(0.0, x, 0.1, "up $up, zoom $zoom")
            assertEquals(below, y, 0.1, "up $up, zoom $zoom")
        }
    }

    @Test fun `with the center of the level before it leaves the map after two steps`() {
        // The bug of 0.7.6: 800 px high map, position 200 px below the middle, zoomed in around the middle
        val old = followCenter(lat, lon, 0.0, 200.0, 15.0, tile)
        assertEquals(400.0, onScreen(old, 0.0, 16).second, 0.1)
        assertEquals(800.0, onScreen(old, 0.0, 17).second, 0.1)
    }

    @Test fun `in the middle and at the edge of the world`() {
        assertEquals(LatLong(lat, lon), followCenter(lat, lon, 12.0, 0.0, 15.0, tile))
        assertTrue(followCenter(85.0, 179.9, 0.0, 5_000.0, 5.0, tile).latitude in 84.0..86.0)
    }
}
