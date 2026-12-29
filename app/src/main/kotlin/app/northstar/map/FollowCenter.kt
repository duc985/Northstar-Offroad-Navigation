package app.northstar.map

import org.mapsforge.core.model.LatLong
import org.mapsforge.core.util.MercatorProjection
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The map's center that puts the own position ([lat], [lon]) [belowPx] pixels below the middle of the screen (negative: above)
 * at [zoom], on a map turned so that [upDeg] points up. The center depends on the zoom level: after every zoom step it has to
 * be calculated again, or the position moves away from its place – twice as far from the middle with each step in.
 */
internal fun followCenter(lat: Double, lon: Double, upDeg: Double, belowPx: Double, zoom: Double, tileSize: Int): LatLong {
    if (belowPx == 0.0) return LatLong(lat, lon)
    val mapSize = (tileSize * 2.0.pow(zoom)).toLong() // also between two levels, while the map glides
    val up = Math.toRadians(upDeg)
    val x = MercatorProjection.longitudeToPixelX(lon, mapSize) + sin(up) * belowPx
    val y = MercatorProjection.latitudeToPixelY(lat, mapSize) - cos(up) * belowPx
    return LatLong(
        MercatorProjection.pixelYToLatitude(y.coerceIn(0.0, mapSize.toDouble()), mapSize),
        MercatorProjection.pixelXToLongitude(x.coerceIn(0.0, mapSize.toDouble()), mapSize),
    )
}
