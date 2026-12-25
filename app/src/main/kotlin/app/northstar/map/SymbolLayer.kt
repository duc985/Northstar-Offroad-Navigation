package app.northstar.map

import org.mapsforge.core.graphics.GraphicFactory
import org.mapsforge.core.mapelements.SymbolContainer
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.layer.labels.LabelLayer
import org.mapsforge.map.layer.labels.LabelStore
import kotlin.math.hypot

/** The map's names and symbols; also tells which symbol (fuel station, café, peak …) is drawn under a finger. */
class SymbolLayer(graphicFactory: GraphicFactory, store: LabelStore) : LabelLayer(graphicFactory, store) {

    /** Place of the drawn symbol nearest to [at], at most [radiusPx] away on the screen; null if there is none. */
    fun symbolAt(at: LatLong, radiusPx: Float): LatLong? {
        val zoom = upperLeft?.zoomLevel ?: return null
        val drawn = elementsToDraw ?: return null
        if (!isVisible) return null // the overview map is shown instead
        val size = MercatorProjection.getMapSize(zoom, displayModel.tileSize)
        val p = MercatorProjection.getPixelAbsolute(at, size)
        // Symbols along a line (one-way arrows …) turn with the map, those of a place stay upright
        return drawn.asSequence().filter { it is SymbolContainer && it.alignCanvas }.map { it.point }
            .minByOrNull { hypot(it.x - p.x, it.y - p.y) }
            ?.takeIf { hypot(it.x - p.x, it.y - p.y) <= radiusPx }
            ?.let { MercatorProjection.fromPixels(it.x, it.y, size) }
    }
}
