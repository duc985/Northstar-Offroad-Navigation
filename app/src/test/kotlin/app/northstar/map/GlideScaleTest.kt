package app.northstar.map

import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.MapPosition
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.core.util.Parameters
import org.mapsforge.map.model.DisplayModel
import org.mapsforge.map.model.MapViewPosition
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The glide between two zoom levels with Mapsforge's own position model. */
class GlideScaleTest {
    @Test fun `lines and arrow keep their size on the enlarged picture`() {
        assertEquals(1f, glideScale(16, null))
        for (z in listOf(15.0, 15.3, 15.99, 16.0)) {
            val level = z.toInt().toByte()
            assertEquals(1.0, glideScale(level, z) * 2.0.pow(z - level), 1e-6)
        }
        // A picture of the level before is still on its way to the screen
        assertEquals(1f, glideScale(17, 16.9)); assertEquals(0.5f, glideScale(14, 16.0))
    }

    @Test fun `mapsforge goes on drawing on the way and rests on a whole level`() {
        val position = MapViewPosition(DisplayModel()).apply { zoomLevelMin = 5; zoomLevelMax = 20 }
        val tile = 256
        try {
            position.setZoomLevel(17, false)
            Parameters.FRACTIONAL_ZOOM = true
            for (i in 100 downTo 0) {
                val z = 14.0 + i * 3 / 100.0
                val c = followCenter(42.4, 2.5, 30.0, 200.0, z, tile)
                position.setMapPosition(MapPosition(c, z, Rotation.NULL_ROTATION), false)
                assertFalse(position.animationInProgress(), "no new picture at zoom $z")
                assertEquals(z, position.zoom, 1e-9)
                // The position stays 200 px from the middle at every size
                val size = (tile * position.scaleFactor).toLong()
                val p = MercatorProjection.getPixelAbsolute(LatLong(42.4, 2.5), size); val m = MercatorProjection.getPixelAbsolute(c, size)
                assertEquals(200.0, kotlin.math.hypot(p.x - m.x, p.y - m.y), 0.1)
            }
            Parameters.FRACTIONAL_ZOOM = false
            assertEquals(14, position.zoomLevel); assertEquals(2.0.pow(14), position.scaleFactor)
            assertFalse(position.animationInProgress())
        } finally {
            Parameters.FRACTIONAL_ZOOM = false
            position.destroy()
        }
    }
}
