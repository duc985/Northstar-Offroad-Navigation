package app.northstar.download

/**
 * OpenAndroMaps overview maps ("Übersichtskarten", openandromaps.org/downloads/ubersichts-karten): the whole world
 * as pre-rendered raster tiles (MBTiles, JPG) for the low zoom levels, from the same GWDG mirror as the maps.
 * Up to their top zoom level Northstar shows them instead of rendering the vector maps.
 */
object OverviewMaps {
    data class Choice(val file: String, val title: String, val maxZoom: Int, val approxBytes: Long, val note: String) {
        val url get() = "$BASE$file"
    }

    private const val BASE = "https://ftp.gwdg.de/pub/misc/openstreetmap/openandromaps/world/"

    val CHOICES = listOf(
        Choice("OAM-World-1-8-J80.mbtiles", "World, zoom 1–8", 8, 480_231_424L, "compact – detail maps from zoom 9"),
        Choice("OAM-World-1-9-J80.mbtiles", "World, zoom 1–9", 9, 1_561_542_656L, "recommended – detail maps from zoom 10"),
        Choice("OAM-World-1-10-J80.mbtiles", "World, zoom 1–10", 10, 4_947_742_720L, "fastest – detail maps from zoom 11"),
    )

    fun byFile(name: String) = CHOICES.firstOrNull { it.file.equals(name, ignoreCase = true) }
}
