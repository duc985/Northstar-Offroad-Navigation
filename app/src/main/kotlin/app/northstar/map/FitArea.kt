package app.northstar.map

import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Dimension
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.MapPosition
import org.mapsforge.core.util.LatLongUtils
import org.mapsforge.core.util.MercatorProjection

/**
 * Map position that shows the whole [area] (north up) in a view of [width] × [height] pixels with [margin] around it.
 * [bottom] more pixels stay free at the lower edge, where buttons cover the map.
 */
internal fun fitArea(area: BoundingBox, width: Int, height: Int, margin: Int, bottom: Int, tileSize: Int): MapPosition {
    val free = Dimension((width - 2 * margin).coerceAtLeast(1), (height - 2 * margin - bottom).coerceAtLeast(1))
    val zoom = LatLongUtils.zoomForBounds(free, area, tileSize).toInt().coerceIn(5, 16).toByte()
    val mapSize = MercatorProjection.getMapSize(zoom, tileSize)
    fun y(lat: Double) = MercatorProjection.latitudeToPixelY(lat, mapSize)
    // The middle in pixels, not in degrees: they differ on long tracks
    val centerY = ((y(area.minLatitude) + y(area.maxLatitude) + bottom) / 2).coerceIn(0.0, mapSize.toDouble())
    return MapPosition(LatLong(MercatorProjection.pixelYToLatitude(centerY, mapSize), area.centerPoint.longitude), zoom)
}
