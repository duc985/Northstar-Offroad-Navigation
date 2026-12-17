package app.northstar.map

import org.mapsforge.map.rendertheme.internal.MapsforgeThemes

/**
 * The bundled map themes to choose from (layers button on the map). The Elevate ones use the bundled, unmodified
 * theme with one of its own styles; the others are the themes that ship with Mapsforge (LGPL).
 */
enum class MapTheme(val title: String, val note: String, internal val elevateStyle: String?, internal val builtIn: MapsforgeThemes?) {
    OFFROAD("Elevate Offroad", "Track grades, surfaces, gates, contour lines", "elv-hiking", null),
    GRAVEL("Elevate Gravel", "Elevate's bike style: surfaces and tracks for gravel riding", "elv-cycling", null),
    CITY("Elevate City", "Elevate's city style: streets, buildings, shops", "elv-city", null),
    MOTORIDER("Motorider", "Road riding: main roads stand out, little clutter", null, MapsforgeThemes.MOTORIDER),
    ROAD("Road", "Classic road map (Mapsforge default): clear road classes and names", null, MapsforgeThemes.DEFAULT),
    OSM("OSM classic", "The familiar OpenStreetMap look (Osmarender)", null, MapsforgeThemes.OSMARENDER),
    BIKER("Biker", "Mapsforge cycling theme", null, MapsforgeThemes.BIKER),
    DARK("Dark", "Dark road map, for the night", null, MapsforgeThemes.DARK);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.name == id } ?: OFFROAD
    }
}

/**
 * A theme id as stored in the settings: a [MapTheme] name, or "file:<name>.zip" for a theme the rider imported
 * ([ThemeFiles]).
 */
object ThemeId {
    const val FILE_PREFIX = "file:"

    fun isImported(id: String?) = id != null && id.startsWith(FILE_PREFIX)

    fun title(id: String?): String =
        if (id != null && isImported(id)) id.removePrefix(FILE_PREFIX).removeSuffix(".zip") else MapTheme.of(id).title

    /** Short name of a theme for cache directories (tiles of one theme are not shown with another). */
    fun cacheSuffix(id: String?): String = when {
        id == null || id == MapTheme.OFFROAD.name -> ""
        else -> "-" + id.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(40)
    }
}