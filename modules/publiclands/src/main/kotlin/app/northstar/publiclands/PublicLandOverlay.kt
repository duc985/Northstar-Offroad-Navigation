package app.northstar.publiclands

import android.util.Log
import app.northstar.core.publiclands.PublicLandLayer
import app.northstar.core.publiclands.PublicLandTiles
import app.northstar.core.publiclands.TileKey
import app.northstar.module.MapFrame
import app.northstar.module.MapOverlay
import org.mapsforge.core.graphics.Bitmap
import org.mapsforge.core.graphics.Canvas
import kotlin.math.floor

/**
 * Draws the offline tiles of the switched-on layers, semi-transparent, over the map. Zoom levels above a layer's
 * last downloaded level scale its tiles up. Tiles that are not on the device are simply left out (no network here).
 * Called on the map's drawing thread; the decoded tiles are kept in a small cache owned by that thread.
 */
class PublicLandOverlay(
    private val store: TileStore,
    private val layers: () -> List<PublicLandLayer>,
    private val alpha: () -> Float,
    /** Size of the screen in pixels (width, height): the map's drawing canvas is larger than what the rider sees. */
    private val screenPx: () -> Pair<Int, Int>,
) : MapOverlay {

    /** Visible area of the last drawn frame (normalized Mercator: minX, minY, maxX, maxY), for "Download visible area". */
    @Volatile var visible: DoubleArray? = null
        private set

    /** Raised when tiles were added or deleted: the drawing thread drops its cache before the next frame. */
    @Volatile private var generation = 0
    private var cachedGeneration = 0

    private val cache = object : LinkedHashMap<String, Bitmap?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>): Boolean =
            (size > MAX_CACHED).also { if (it) eldest.value?.decrementRefCount() }
    }

    fun tilesChanged() { generation++ }

    override fun draw(canvas: Canvas, frame: MapFrame) {
        // Also on a rotated map without a margin: the canvas is drawn north-up and turned as a whole afterwards, so
        // nothing outside of it is ever seen (a margin only pushed the tile count over MAX_DRAWN – overlay gone)
        visible = visibleArea(frame)

        val gen = generation
        if (gen != cachedGeneration) { clearCache(); cachedGeneration = gen }

        val a = alpha()
        val wasFiltering = canvas.isFilterBitmap
        canvas.isFilterBitmap = true
        try {
            // Land areas first, the roads and trails on top of them
            for (layer in layers().sortedBy { DRAW_ORDER.indexOf(it) }) {
                val z = PublicLandTiles.sourceZoom(layer, frame.zoom) ?: continue
                val n = 1 shl z
                val tilePx = frame.worldSize / n
                val x0 = floor(frame.minX(0f) * n).toInt().coerceIn(0, n - 1)
                val x1 = floor(frame.maxX(0f) * n).toInt().coerceIn(0, n - 1)
                val y0 = floor(frame.minY(0f) * n).toInt().coerceIn(0, n - 1)
                val y1 = floor(frame.maxY(0f) * n).toInt().coerceIn(0, n - 1)
                if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1) > MAX_DRAWN) continue // far zoomed out: not worth it
                for (x in x0..x1) for (y in y0..y1) {
                    val bmp = bitmap(layer, TileKey(z, x, y), frame) ?: continue
                    val left = (x * tilePx - frame.originX); val top = (y * tilePx - frame.originY)
                    canvas.drawBitmap(
                        bmp, 0, 0, bmp.width, bmp.height,
                        floor(left).toInt(), floor(top).toInt(), floor(left + tilePx).toInt() + 1, floor(top + tilePx).toInt() + 1, a,
                    )
                }
            }
        } finally {
            canvas.isFilterBitmap = wasFiltering
        }
    }

    /** What the rider sees: the screen-sized middle of the drawing canvas (normalized Mercator). */
    private fun visibleArea(frame: MapFrame): DoubleArray {
        val (sw, sh) = screenPx()
        val w = (if (sw > 0) minOf(sw.toFloat(), frame.width) else frame.width) / 2.0
        val h = (if (sh > 0) minOf(sh.toFloat(), frame.height) else frame.height) / 2.0
        val cx = (frame.originX + frame.width / 2.0); val cy = (frame.originY + frame.height / 2.0)
        return doubleArrayOf((cx - w) / frame.worldSize, (cy - h) / frame.worldSize, (cx + w) / frame.worldSize, (cy + h) / frame.worldSize)
    }

    private fun bitmap(layer: PublicLandLayer, t: TileKey, frame: MapFrame): Bitmap? {
        val key = "${layer.key}/${t.z}/${t.x}/${t.y}"
        if (cache.containsKey(key)) return cache[key]
        val f = store.file(layer, t)
        val bmp = if (!f.isFile) null else runCatching {
            f.inputStream().buffered().use { frame.graphics.createTileBitmap(it, layer.tilePx, true) }
        }.onFailure { Log.w("PublicLands", "unreadable tile $key", it); f.delete() }.getOrNull()
        cache[key] = bmp // also "not there": asked again after the next download (tilesChanged)
        return bmp
    }

    private fun clearCache() {
        for (b in cache.values) b?.decrementRefCount()
        cache.clear()
    }

    private companion object {
        const val MAX_CACHED = 80
        const val MAX_DRAWN = 120
        val DRAW_ORDER = listOf(PublicLandLayer.SMA, PublicLandLayer.MVUM)
    }
}
