package app.northstar.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.PathParser
import app.northstar.core.gpx.PoiKind
import org.mapsforge.map.android.graphics.AndroidGraphicFactory

/**
 * Map symbols for GPX waypoints: a colored round badge with a white glyph per [PoiKind]. The glyphs are
 * Material icon shapes (Apache 2.0, 24×24) – Garmin symbol names are only mapped to them, Garmin's own
 * artwork is not used. Bitmaps are cached per kind, color and size.
 */
class PoiIcons {
    private val cache = HashMap<Triple<PoiKind, Int, Int>, org.mapsforge.core.graphics.Bitmap>()
    private val glyphs = HashMap<PoiKind, Path>()

    /** Android bitmap of a symbol, [sizePx] wide (also for the settings preview). */
    fun androidBitmap(kind: PoiKind, color: Int, sizePx: Int): Bitmap =
        draw(glyphs.getOrPut(kind) { PathParser.createPathFromPathData(GLYPHS.getValue(kind)) }, color, sizePx)

    /** A cup, only for the search: as a POI a café is food like a restaurant. */
    fun cafe(color: Int, sizePx: Int): Bitmap = draw(PathParser.createPathFromPathData(CUP), color, sizePx)

    private fun draw(glyph: Path, color: Int, sizePx: Int): Bitmap {
        val s = sizePx.coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = s / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.FILL; paint.color = color
        c.drawCircle(r, r, r - 1f, paint)
        paint.style = Paint.Style.STROKE; paint.color = 0xFFFFFFFF.toInt(); paint.strokeWidth = (s / 14f).coerceAtLeast(1.5f)
        c.drawCircle(r, r, r - paint.strokeWidth / 2 - 0.5f, paint)
        val scale = s * 0.58f / 24f
        val m = Matrix().apply { setScale(scale, scale); postTranslate(r - 12f * scale, r - 12f * scale) }
        val p = Path(glyph).apply { transform(m) }
        paint.style = Paint.Style.FILL; paint.color = 0xFFFFFFFF.toInt()
        c.drawPath(p, paint)
        return bmp
    }

    /** Mapsforge bitmap for drawing on the map (the map's drawing thread; [clear] comes from the main thread). */
    @Synchronized
    fun get(kind: PoiKind, color: Int, sizePx: Int): org.mapsforge.core.graphics.Bitmap =
        cache.getOrPut(Triple(kind, color, sizePx)) {
            AndroidGraphicFactory.convertToBitmap(BitmapDrawable(null, androidBitmap(kind, color, sizePx)))
        }

    /** Forgets the bitmaps; not recycled, because one may be being drawn right now – the memory is freed on its own. */
    @Synchronized
    fun clear() = cache.clear()

    companion object {
        private const val CUP = "M20,3H4v10c0,2.21 1.79,4 4,4h6c2.21,0 4,-1.79 4,-4v-3h2c1.11,0 2,-0.9 2,-2V5c0,-1.11 -0.9,-2 -2,-2zM20,8h-2V5h2v3zM4,19h16v2H4z"
        private val GLYPHS: Map<PoiKind, String> = mapOf(
            PoiKind.FUEL to "M19.77,7.23l0.01,-0.01 -3.72,-3.72L15,4.56l2.11,2.11c-0.94,0.36 -1.61,1.26 -1.61,2.33 0,1.38 1.12,2.5 2.5,2.5 0.36,0 0.69,-0.08 1,-0.21v7.21c0,0.55 -0.45,1 -1,1s-1,-0.45 -1,-1V14c0,-1.1 -0.9,-2 -2,-2h-1V5c0,-1.1 -0.9,-2 -2,-2H6c-1.1,0 -2,0.9 -2,2v16h10v-7.5h1.5v5c0,1.38 1.12,2.5 2.5,2.5s2.5,-1.12 2.5,-2.5V9c0,-0.69 -0.28,-1.32 -0.73,-1.77zM12,10H6V5h6v5zM18,10c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1 1,0.45 1,1 -0.45,1 -1,1z",
            PoiKind.CAMPING to "M12,3L1.5,21h8l2.5,-5 2.5,5h8z",
            PoiKind.FOOD to "M11,9H9V2H7v7H5V2H3v7c0,2.12 1.66,3.84 3.75,3.97V22h2.5v-9.03C11.34,12.84 13,11.12 13,9V2h-2v7zM16,6v8h2.5v8H21V2c-2.76,0 -5,2.24 -5,4z",
            PoiKind.LODGING to "M7,13c1.66,0 3,-1.34 3,-3S8.66,7 7,7s-3,1.34 -3,3 1.34,3 3,3zM19,7h-8v7H3V5H1v15h2v-3h18v3h2v-9c0,-2.21 -1.79,-4 -4,-4z",
            PoiKind.PARKING to "M13,3H6v18h4v-6h3c3.31,0 6,-2.69 6,-6s-2.69,-6 -6,-6zM13.2,11H10V7h3.2c1.1,0 2,0.9 2,2s-0.9,2 -2,2z",
            PoiKind.SCENIC to "M14,6l-3.75,5 2.85,3.8 -1.6,1.2C9.81,13.75 7,10 7,10l-6,8h22L14,6z",
            PoiKind.WATER to "M12,2c-5.33,4.55 -8,8.48 -8,11.8 0,4.98 3.8,8.2 8,8.2s8,-3.22 8,-8.2C20,10.48 17.33,6.55 12,2z",
            PoiKind.SHOP to "M7,18c-1.1,0 -1.99,0.9 -1.99,2S5.9,22 7,22s2,-0.9 2,-2 -0.9,-2 -2,-2zM1,2v2h2l3.6,7.59 -1.35,2.45c-0.16,0.28 -0.25,0.61 -0.25,0.96 0,1.1 0.9,2 2,2h12v-2H7.42c-0.14,0 -0.25,-0.11 -0.25,-0.25l0.03,-0.12 0.9,-1.63h7.45c0.75,0 1.41,-0.41 1.75,-1.03l3.58,-6.49C21.25,4.82 21.36,4.66 21.36,4.5 21.36,3.95 20.91,3.5 20.36,3.5H5.21l-0.94,-2H1zM17,18c-1.1,0 -1.99,0.9 -1.99,2s0.89,2 1.99,2 2,-0.9 2,-2 -0.9,-2 -2,-2z",
            PoiKind.REPAIR to "M22.7,19l-9.1,-9.1c0.9,-2.3 0.4,-5 -1.5,-6.9 -2,-2 -5,-2.4 -7.4,-1.3L9,6 6,9 1.6,4.7C0.4,7.1 0.9,10.1 2.9,12.1c1.9,1.9 4.6,2.4 6.9,1.5l9.1,9.1c0.4,0.4 1,0.4 1.4,0l2.3,-2.3c0.5,-0.4 0.5,-1.1 0.1,-1.4z",
            PoiKind.MEDICAL to "M10,3h4v7h7v4h-7v7h-4v-7H3v-4h7z",
            PoiKind.DANGER to "M1,21h22L12,2 1,21zM13,18h-2v-2h2v2zM13,14h-2v-4h2v4z",
            PoiKind.INFO to "M11,7h2v2h-2zM11,11h2v8h-2z",
            PoiKind.FLAG to "M14.4,6L14,4H5v17h2v-7h5.6l0.4,2h7V6z",
            PoiKind.CHURCH to "M10.5,2h3v5h5v3h-5v12h-3V10h-5V7h5z",
            PoiKind.DEFAULT to "M12,7a5,5 0,1 0,0.001 0z",
        )
    }
}
