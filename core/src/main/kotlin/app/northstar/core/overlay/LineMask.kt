package app.northstar.core.overlay

import app.northstar.core.publiclands.PublicLandTiles
import app.northstar.core.publiclands.TileKey
import java.util.BitSet
import kotlin.math.floor

/**
 * Which places lie on a line of [pack]: looks at the pixels of its tiles at the last zoom level. [keys]: the tiles that
 * exist; [read]: the line pixels of one of them, row by row. Keeps the last few tiles: a track goes from one to the next.
 */
class LineMask(pack: OverlayPack, private val keys: Set<TileKey>, private val read: (TileKey) -> BitSet) {
    private val z = pack.maxZoom
    private val px = pack.tilePx
    private val masks = object : LinkedHashMap<TileKey, BitSet>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TileKey, BitSet>) = size > KEPT
    }

    fun covers(lat: Double, lon: Double): Boolean {
        val n = 1 shl z
        val x = PublicLandTiles.mercX(lon) * n; val y = PublicLandTiles.mercY(lat) * n
        val key = TileKey(z, floor(x).toInt(), floor(y).toInt())
        if (key !in keys) return false
        val mask = masks.getOrPut(key) { read(key) }
        val i = ((x - key.x) * px).toInt().coerceIn(0, px - 1); val j = ((y - key.y) * px).toInt().coerceIn(0, px - 1)
        return mask[j * px + i]
    }

    companion object {
        const val KEPT = 8

        /** More than half opaque: part of a line, not its soft edge. */
        fun isLine(argb: Int): Boolean = argb ushr 24 > 127
    }
}
