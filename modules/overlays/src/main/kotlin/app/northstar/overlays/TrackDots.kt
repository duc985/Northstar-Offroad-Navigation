package app.northstar.overlays

import android.graphics.BitmapFactory
import android.util.Log
import app.northstar.core.gpx.Track
import app.northstar.core.overlay.NightLook
import app.northstar.core.overlay.OverlayKind
import app.northstar.core.overlay.Stretch
import app.northstar.core.overlay.TrackStretches
import app.northstar.core.publiclands.TileKey
import app.northstar.module.MapFrame
import app.northstar.module.TrackOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.Paint
import org.mapsforge.core.graphics.Style
import java.util.BitSet
import java.util.IdentityHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor

/**
 * Dots on the tracks where they run along a published right of way of a switched-on pack. The lines are looked up in the
 * tiles of the pack (about 20 m wide to each side at the last zoom level), once per track and off the drawing thread.
 */
internal class TrackDots(private val scope: CoroutineScope, private val redraw: () -> Unit) : TrackOverlay {
    private class Found(val track: Track, val stretches: List<Stretch>, val color: Int) {
        /** Mercator x, y, … of the dots for one zoom level (drawing thread only). */
        var zoom = -1
        var dots = DoubleArray(0)
    }

    /** What was found for one set of packs; replaced as a whole when the packs change. */
    private class Results(val packs: List<PackTiles>) {
        val started = IdentityHashMap<Track, Unit>() // drawing thread only
        @Volatile var found: Map<Track, List<Found>> = emptyMap()
    }

    @Volatile private var results: Results? = null
    private var fill: Paint? = null
    private var edge: Paint? = null

    /** The packs whose lines count; empty = no dots. Main thread. */
    fun setPacks(open: List<PackTiles>) {
        val rights = open.filter { it.pack.kind == OverlayKind.RIGHTS }
        results = if (rights.isEmpty()) null else Results(rights)
    }

    override fun draw(canvas: Canvas, frame: MapFrame, tracks: List<Track>) {
        val r = results ?: return
        for (t in tracks) if (r.started.put(t, Unit) == null) scope.launch(Dispatchers.Default) { find(r, t) }
        if (r.started.size > tracks.size + MAX_FORGOTTEN) { // tracks switched off or deleted meanwhile
            r.started.keys.retainAll { k -> tracks.any { it === k } }
            synchronized(r) { r.found = r.found.filterKeys { k -> tracks.any { it === k } } }
        }
        if (frame.zoom < MIN_ZOOM) return
        val inner = fill ?: frame.graphics.createPaint().apply { setStyle(Style.FILL) }.also { fill = it }
        val outer = edge ?: frame.graphics.createPaint().apply { setStyle(Style.FILL) }.also { edge = it }
        outer.setColor(if (frame.night) NightLook.counter(EDGE) else EDGE)
        val radius = (RADIUS_DP * frame.density).toInt().coerceAtLeast(2)
        val rim = (EDGE_DP * frame.density).toInt().coerceAtLeast(1)
        val found = r.found
        for (t in tracks) for (f in found[t].orEmpty()) {
            if (f.zoom != frame.zoom) place(f, frame)
            inner.setColor(if (frame.night) NightLook.counter(f.color) else f.color)
            for (i in f.dots.indices step 2) {
                val x = frame.x(f.dots[i]); val y = frame.y(f.dots[i + 1])
                if (x < -MARGIN || y < -MARGIN || x > frame.width + MARGIN || y > frame.height + MARGIN) continue
                canvas.drawCircle(x.toInt(), y.toInt(), radius + rim, outer)
                canvas.drawCircle(x.toInt(), y.toInt(), radius, inner)
            }
        }
    }

    private fun place(f: Found, frame: MapFrame) {
        val lat = f.track.points[0].lat
        val metersPerPx = EARTH_M * cos(lat * PI / 180) / frame.worldSize
        f.dots = TrackStretches.dots(f.track, f.stretches, (SPACING_DP * frame.density * metersPerPx).coerceAtLeast(1.0))
        for (i in f.dots.indices step 2) {
            val la = f.dots[i]; val lo = f.dots[i + 1]
            f.dots[i] = MapFrame.mercatorX(lo); f.dots[i + 1] = MapFrame.mercatorY(la)
        }
        f.zoom = frame.zoom
    }

    private fun find(r: Results, track: Track) {
        if (results !== r) return
        val list = runCatching {
            r.packs.mapNotNull { p ->
                val lines = LineMask(p)
                TrackStretches.find(track, lines::covers).takeIf { it.isNotEmpty() }?.let { Found(track, it, p.pack.color) }
            }
        }.onFailure { Log.w("Overlays", "dots", it) }.getOrNull().orEmpty()
        if (list.isEmpty()) return
        synchronized(r) { r.found = IdentityHashMap(r.found).apply { put(track, list) } }
        if (results === r) redraw()
    }

    /** Which pixels of the pack's tiles belong to a line. Keeps the last few tiles: a track goes from one to the next. */
    private class LineMask(private val tiles: PackTiles) {
        private val z = tiles.pack.maxZoom
        private val px = tiles.pack.tilePx
        private val masks = object : LinkedHashMap<TileKey, BitSet>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TileKey, BitSet>) = size > 8
        }

        fun covers(lat: Double, lon: Double): Boolean {
            val n = 1 shl z
            val x = MapFrame.mercatorX(lon) * n; val y = MapFrame.mercatorY(lat) * n
            val key = TileKey(z, floor(x).toInt(), floor(y).toInt())
            if (key !in tiles.keys) return false
            val mask = masks.getOrPut(key) { read(key) }
            val i = ((x - key.x) * px).toInt().coerceIn(0, px - 1); val j = ((y - key.y) * px).toInt().coerceIn(0, px - 1)
            return mask[j * px + i]
        }

        private fun read(key: TileKey): BitSet {
            val out = BitSet(px * px)
            val bytes = tiles.read(key) ?: return out // checked there: a PNG of the expected size
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return out
            val row = IntArray(px)
            if (bmp.width == px && bmp.height == px) for (j in 0 until px) {
                bmp.getPixels(row, 0, px, 0, j, px, 1)
                for (i in 0 until px) if (row[i] ushr 24 > 127) out.set(j * px + i)
            }
            bmp.recycle()
            return out
        }
    }

    private companion object {
        const val MIN_ZOOM = 10
        const val RADIUS_DP = 4.5f
        const val EDGE_DP = 1.3f
        const val SPACING_DP = 24f
        const val EDGE = 0xFF142800.toInt()
        const val MARGIN = 20f
        const val EARTH_M = 40_075_016.7
        const val MAX_FORGOTTEN = 32
    }
}
