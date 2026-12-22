package app.northstar.overlays

import android.util.Log
import app.northstar.core.publiclands.TileKey
import app.northstar.module.MapFrame
import app.northstar.module.MapOverlay
import org.mapsforge.core.graphics.Bitmap
import org.mapsforge.core.graphics.Canvas
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Draws the tiles of the switched-on packs over the map. Zoom levels above a pack's last one scale its tiles up.
 * Called on the map's drawing thread; the decoded tiles are kept in a small cache owned by that thread.
 */
internal class RegionOverlay(
    private val packs: () -> List<PackTiles>,
    private val alpha: () -> Float,
) : MapOverlay {
    private val cache = object : LinkedHashMap<String, Bitmap?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>): Boolean =
            (size > MAX_CACHED).also { if (it) eldest.value?.decrementRefCount() }
    }

    override fun draw(canvas: Canvas, frame: MapFrame) {
        // On a rotated map the corners reach beyond the unrotated view
        val margin = if (frame.rotationDegrees != 0f) hypot(frame.width, frame.height) / 2f else 0f
        val a = alpha()
        val wasFiltering = canvas.isFilterBitmap
        canvas.isFilterBitmap = true
        try {
            for (tiles in packs()) {
                val z = tiles.pack.sourceZoom(frame.zoom) ?: continue
                val n = 1 shl z
                val tilePx = frame.worldSize / n
                val x0 = floor(frame.minX(margin) * n).toInt().coerceIn(0, n - 1)
                val x1 = floor(frame.maxX(margin) * n).toInt().coerceIn(0, n - 1)
                val y0 = floor(frame.minY(margin) * n).toInt().coerceIn(0, n - 1)
                val y1 = floor(frame.maxY(margin) * n).toInt().coerceIn(0, n - 1)
                if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1) > MAX_DRAWN) continue
                for (x in x0..x1) for (y in y0..y1) {
                    val bmp = bitmap(tiles, TileKey(z, x, y), frame) ?: continue
                    val left = x * tilePx - frame.originX; val top = y * tilePx - frame.originY
                    // Edges rounded the same way on both sides: neighbors meet without a gap or a double-drawn seam
                    canvas.drawBitmap(
                        bmp, 0, 0, bmp.width, bmp.height,
                        floor(left).toInt(), floor(top).toInt(), floor(left + tilePx).toInt(), floor(top + tilePx).toInt(), a,
                    )
                }
            }
        } finally {
            canvas.isFilterBitmap = wasFiltering
        }
    }

    private fun bitmap(tiles: PackTiles, t: TileKey, frame: MapFrame): Bitmap? {
        val key = "${tiles.pack.key}/${t.z}/${t.x}/${t.y}"
        if (cache.containsKey(key)) return cache[key]
        val bmp = runCatching {
            tiles.read(t)?.let { frame.graphics.createTileBitmap(it.inputStream(), tiles.pack.tilePx, true) }
        }.onFailure { Log.w("Overlays", "unreadable tile $key", it) }.getOrNull()
        cache[key] = bmp // also "not there": most tiles of a pack are empty
        return bmp
    }

    private companion object {
        const val MAX_CACHED = 80
        const val MAX_DRAWN = 120
    }
}
