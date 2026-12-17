package app.northstar.map

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import app.northstar.core.search.MapPoiCategory
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import java.util.zip.ZipInputStream

/**
 * The symbols the Elevate theme draws for the map's own POIs, read unchanged from the bundled zip – so the settings show
 * them in the very colors of the map (a fuel station is violet there, while the rider's own POIs have the chosen color).
 */
object ThemeSymbols {
    /** One typical symbol per category. */
    internal val FILES: Map<MapPoiCategory, String> = mapOf(
        MapPoiCategory.FUEL to "s_fuel",
        MapPoiCategory.WORKSHOP to "s_car_shop",
        MapPoiCategory.LODGING to "s_hotel",
        MapPoiCategory.FOOD to "s_restaurant",
        MapPoiCategory.WATER to "s_drinking_water",
        MapPoiCategory.VIEWPOINT to "s_viewpoint",
        MapPoiCategory.PARKING to "s_parking",
        MapPoiCategory.SHOPS to "s_supermarket",
        MapPoiCategory.EMERGENCY to "s_hospital",
        MapPoiCategory.REST to "s_picnic_site",
        MapPoiCategory.SIGHTS to "s_castle",
        MapPoiCategory.SERVICES to "s_info_board",
    )

    /** The sizes used last: settings preview and category dialog. The size slider would otherwise pile up a set per step. */
    private val cache = object : LinkedHashMap<Int, Map<MapPoiCategory, Bitmap>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Map<MapPoiCategory, Bitmap>>) = size > CACHED_SIZES
    }
    private const val CACHED_SIZES = 2

    /** Symbols [px] high; empty for the themes that bring their own symbols (Motorider, imported …). Call in the background. */
    @Synchronized
    fun load(context: Context, themeId: String?, px: Int): Map<MapPoiCategory, Bitmap> {
        if (ThemeId.isImported(themeId) || MapTheme.of(themeId).elevateStyle == null) return emptyMap()
        return cache.getOrPut(px) {
            runCatching {
                val names = FILES.entries.associate { (c, f) -> "ele-res/$f.svg" to c }
                val out = mutableMapOf<MapPoiCategory, Bitmap>()
                ZipInputStream(context.assets.open("Elevate.zip")).use { zip ->
                    generateSequence { zip.nextEntry }.forEach { e ->
                        val c = names[e.name] ?: return@forEach
                        val svg = zip.readBytes().inputStream()
                        // Own copy: Mapsforge keeps its bitmap in a global list until it is released
                        val drawn = AndroidGraphicFactory.INSTANCE.renderSvg(svg, 1f, 0, px, 100, "settings-${e.name}-$px".hashCode())
                        out[c] = AndroidGraphicFactory.getBitmap(drawn).let { it.copy(Bitmap.Config.ARGB_8888, false) }
                        drawn.decrementRefCount()
                    }
                }
                out
            }.onFailure { Log.w("ThemeSymbols", "theme symbols unreadable", it) }.getOrDefault(emptyMap())
        }
    }
}
