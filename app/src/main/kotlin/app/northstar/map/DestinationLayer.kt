package app.northstar.map

import app.northstar.core.search.NamedPlace
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Point
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.Layer

/** A pin at the destination ([app.northstar.search.Destination]), upright on a rotated map. */
class DestinationLayer : Layer() {
    @Volatile private var place: NamedPlace? = null

    private val gf = AndroidGraphicFactory.INSTANCE
    private val fill = gf.createPaint().apply { setColor(PIN); setStyle(Style.FILL) }
    private val stroke = gf.createPaint().apply { setColor(0xFFFFFFFF.toInt()); setStyle(Style.STROKE) }
    private val dot = gf.createPaint().apply { setColor(0xFFFFFFFF.toInt()); setStyle(Style.FILL) }
    private val path = gf.createPath()

    fun set(p: NamedPlace?) {
        place = p
        requestRedraw()
    }

    override fun draw(boundingBox: BoundingBox, zoomLevel: Byte, canvas: Canvas, topLeftPoint: Point, rotation: Rotation) {
        val p = place ?: return
        val s = displayModel.scaleFactor
        val mapSize = MercatorProjection.getMapSize(zoomLevel, displayModel.tileSize)
        val x = (MercatorProjection.longitudeToPixelX(p.lon, mapSize) - topLeftPoint.x).toFloat()
        val y = (MercatorProjection.latitudeToPixelY(p.lat, mapSize) - topLeftPoint.y).toFloat()
        val rotated = !Rotation.noRotation(rotation)
        if (rotated) canvas.rotate(Rotation(-rotation.degrees, x, y))
        // Teardrop pin: the tip on the place, the round head above it
        val r = 14f * s
        val head = y - 2.6f * r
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
