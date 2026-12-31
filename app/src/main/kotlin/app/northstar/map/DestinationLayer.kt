package app.northstar.map

import app.northstar.core.overlay.PinTap
import app.northstar.core.search.NamedPlace
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Point
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.Layer
import kotlin.math.hypot

/** A pin at the destination ([app.northstar.search.Destination]), upright on a rotated map. */
class DestinationLayer : Layer() {
    @Volatile private var place: NamedPlace? = null
    // As drawn last
    @Volatile private var zoom: Byte = 0
    @Volatile private var turned = 0f

    /** The rider tapped the pin. */
    var onTap: (() -> Unit)? = null

    private val gf = AndroidGraphicFactory.INSTANCE
    private val fill = gf.createPaint().apply { setColor(PIN); setStyle(Style.FILL) }
    private val stroke = gf.createPaint().apply { setColor(0xFFFFFFFF.toInt()); setStyle(Style.STROKE) }
    private val dot = gf.createPaint().apply { setColor(0xFFFFFFFF.toInt()); setStyle(Style.FILL) }
    private val path = gf.createPath()

    fun set(p: NamedPlace?) {
        place = p
        requestRedraw()
    }

    /** Above the tracks, so asked first; the symbol the tip stands on is left to them. */
    override fun onTap(tapLatLong: LatLong?, layerXY: Point?, tapXY: Point?): Boolean {
        val cb = onTap ?: return false
        val (x, y) = tapLatLong?.let(::fromTip) ?: return false
        if (!PinTap.isOnHead(x, y, turned)) return false
        cb()
        return true
    }

    /** The place of the pin is drawn at most [radiusDp] away from [at]. */
    fun isAt(at: LatLong, radiusDp: Float): Boolean = fromTip(at)?.let { (x, y) -> hypot(x, y) <= radiusDp } == true

    /** From the pin's tip to [at] on the map (before it is turned), in dp. */
    private fun fromTip(at: LatLong): Pair<Float, Float>? {
        val p = place ?: return null
        if (zoom.toInt() == 0) return null // not drawn yet
        val size = MercatorProjection.getMapSize(zoom, displayModel.tileSize)
        val x = MercatorProjection.longitudeToPixelX(at.longitude, size) - MercatorProjection.longitudeToPixelX(p.lon, size)
        val y = MercatorProjection.latitudeToPixelY(at.latitude, size) - MercatorProjection.latitudeToPixelY(p.lat, size)
        return (x / displayModel.scaleFactor).toFloat() to (y / displayModel.scaleFactor).toFloat()
    }

    override fun draw(boundingBox: BoundingBox, zoomLevel: Byte, canvas: Canvas, topLeftPoint: Point, rotation: Rotation) {
        val p = place ?: return
        zoom = zoomLevel
        turned = if (Rotation.noRotation(rotation)) 0f else rotation.degrees
        val s = displayModel.scaleFactor
        val mapSize = MercatorProjection.getMapSize(zoomLevel, displayModel.tileSize)
        val x = (MercatorProjection.longitudeToPixelX(p.lon, mapSize) - topLeftPoint.x).toFloat()
        val y = (MercatorProjection.latitudeToPixelY(p.lat, mapSize) - topLeftPoint.y).toFloat()
        val rotated = !Rotation.noRotation(rotation)
        if (rotated) canvas.rotate(Rotation(-rotation.degrees, x, y))
        // Teardrop pin: the tip on the place, the round head above it
        val r = PinTap.HEAD_RADIUS * s
        val head = y - PinTap.HEAD_ABOVE_TIP * s
        path.clear()
        path.moveTo(x, y)
        path.lineTo(x - r * 0.92f, head + r * 0.4f)
        path.lineTo(x + r * 0.92f, head + r * 0.4f)
        path.close()
        stroke.setStrokeWidth(3f * s)
        canvas.drawPath(path, stroke)
        canvas.drawCircle(x.toInt(), head.toInt(), (r + 1.5f * s).toInt(), stroke)
        canvas.drawPath(path, fill)
        canvas.drawCircle(x.toInt(), head.toInt(), r.toInt(), fill)
        canvas.drawCircle(x.toInt(), head.toInt(), (r * 0.4f).toInt(), dot)
        if (rotated) canvas.rotate(Rotation(rotation.degrees, x, y))
    }

    private companion object {
        const val PIN = 0xFFE53935.toInt()
    }
}
