package app.northstar.map

import android.content.Context
import android.util.Log
import org.mapsforge.map.rendertheme.XmlRenderTheme
import org.mapsforge.map.rendertheme.XmlRenderThemeMenuCallback
import org.mapsforge.map.rendertheme.XmlRenderThemeStyleMenu
import org.mapsforge.map.rendertheme.ZipRenderTheme
import org.mapsforge.map.rendertheme.ZipXmlThemeResourceProvider
import org.mapsforge.map.rendertheme.internal.MapsforgeThemes
import java.io.InputStream
import java.util.zip.ZipInputStream

private const val TAG = "ThemeLoader"

/**
 * Map theme: OpenAndroMaps "Elevate" by Tobias Kühn, bundled unmodified and complete in assets/Elevate.zip
 * (CC BY-NC-SA 4.0 / CC BY-ND 4.0, see THIRD_PARTY.md), with a fixed preset (its own style menu) for off-road
 * motorcycling – or one of its other styles, a Mapsforge built-in theme ([MapTheme]), or a theme the rider
 * imported as .zip (id "file:<name>", stored in files/themes; not bundled, e.g. Gravelate).
 */
object ThemeLoader {
    /**
     * Based on the "hiking" style (shows track grades/tracktype and contour lines). Route overlays
     * (hiking/cycling/MTB) clutter the track display and are off; off-road relevant overlays are on.
     */
    private val ENABLE = setOf(
        "elv-road_surfaces-h", // extended road surfaces
        "elv-barriers-h",      // barriers, gates
        "elv-car-h",           // car dealers, tolls, junctions
        "elv-shops-h",         // fuel stations (!), shops – which POIs show is chosen in "Map POIs"
        "elv-tourism-h",       // sights – likewise
        "elv-accommodation-h", // camping, accommodation
        "elv-restaurants-h",
        "elv-emergency-h",
        "elv-settlements-h", "elv-landscapefeat-h", "elv-borders-h", "elv-background-h", "elv-amenities-h",
    )
    private val DISABLE = setOf(
        "elv-h_routes", "elv-h_s_routes", "elv-waymarks", "elv-acc_allowed-h",
        "elv-pubtrans-h", "elv-sports-h", "elv-buildings-h",
    )
    /**
     * Elevate keeps the fuel stations among the shops, which most of its styles leave off: these overlays are on in
     * every style, because the rider chooses the POIs himself ([PoiHidingDataStore]).
     */
    internal val POI_OVERLAYS = listOf("elv-shops-", "elv-tourism-")
    private const val ASSET = "Elevate.zip"

    fun load(context: Context, id: String?): XmlRenderTheme {
        if (ThemeId.isImported(id)) {
            return runCatching { loadZip(ThemeFiles.file(context, id!!).inputStream(), null) }
                .onFailure { Log.e(TAG, "imported theme $id could not be loaded", it) }
                .getOrElse { load(context, MapTheme.OFFROAD.name) }
        }
        val theme = MapTheme.of(id)
        theme.builtIn?.let { return it }
        return try {
            FuelFirst(loadZip(context.assets.open(ASSET), "Elevate.xml", StyleMenu(theme.elevateStyle ?: "elv-hiking", offroad = theme == MapTheme.OFFROAD)))
        } catch (e: Exception) {
            Log.e(TAG, "Elevate theme could not be loaded, using built-in theme", e)
            MapsforgeThemes.DEFAULT
        }
    }

    /** A theme inside a zip: the xml named [xmlSuffix] (or the first one), resources from the same zip. */
    internal fun loadZip(
        stream: InputStream, xmlSuffix: String?, menu: XmlRenderThemeMenuCallback? = null,
    ): XmlRenderTheme {
        val bytes = stream.use { it.readBytes() }
        val names = ZipInputStream(bytes.inputStream()).use(ZipXmlThemeResourceProvider::scanXmlThemes)
        val xmlName = names.firstOrNull { xmlSuffix == null || it.endsWith(xmlSuffix, ignoreCase = true) } ?: error("no theme xml")
        val provider = ZipXmlThemeResourceProvider(ZipInputStream(bytes.inputStream()))
        return ZipRenderTheme(xmlName, provider, menu)
    }

    /**
     * Where symbols overlap only the one with the highest priority is drawn, and in Elevate a car dealer beats the fuel
     * station beside it. For a motorcycle trip fuel comes first: raised while the theme is read, the bundled file stays as it is.
     */
    internal class FuelFirst(private val theme: XmlRenderTheme) : XmlRenderTheme by theme {
        override fun getRenderThemeAsStream(): InputStream =
            raiseFuel(theme.renderThemeAsStream.use { it.readBytes() }.decodeToString()).byteInputStream()
    }

    internal fun raiseFuel(xml: String): String = xml.replace(FUEL_SYMBOL, "$1" + FUEL_PRIORITY + "$2")

    private val FUEL_SYMBOL = Regex("(<symbol id=\"s_fuel\" priority=\")\\d+(\")")
    private const val FUEL_PRIORITY = 95

    private class StyleMenu(private val style: String, private val offroad: Boolean) : XmlRenderThemeMenuCallback {
        override fun getCategories(menu: XmlRenderThemeStyleMenu): Set<String> {
            val layer = menu.getLayer(style) ?: menu.getLayer(menu.defaultValue)
            val categories = layer.categories.toMutableSet()
            layer.overlays
                .filter { o -> POI_OVERLAYS.any { o.id.startsWith(it) } || o.let { if (offroad) (it.isEnabled || it.id in ENABLE) && it.id !in DISABLE else it.isEnabled } }
                .forEach { categories += it.categories }
            return categories
        }
    }
}
