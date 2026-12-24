package app.northstar.core.route

import app.northstar.core.GeoPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.sinh

/** The routing files of BRouter: one per 5°×5°, named after the south-west corner ("E10_N45"). */
object RoutingTiles {
    private val NAME = Regex("[EW](\\d{1,3})_[NS](\\d{1,2})")

    /** Names go into file names and addresses: nothing but a tile name may get there. */
    fun isName(name: String): Boolean {
        val m = NAME.matchEntire(name) ?: return false
        val (lon, lat) = m.destructured
        return lon.toInt() <= 180 && lat.toInt() <= 90 && lon.toInt() % 5 == 0 && lat.toInt() % 5 == 0
    }

    fun of(p: GeoPoint): String = name(cell(p.lon.coerceIn(-180.0, 179.999)), cell(p.lat.coerceIn(-90.0, 89.999)))

    /** The tiles in an area; empty when it needs more than [max] (zoomed out too far to mean a riding area). */
    fun inArea(south: Double, west: Double, north: Double, east: Double, max: Int = 12): List<String> {
        if (!(south <= north && west <= east)) return emptyList()
        val lats = cell(south.coerceIn(-90.0, 89.999))..cell(north.coerceIn(-90.0, 89.999)) step 5
        val lons = cell(west.coerceIn(-180.0, 179.999))..cell(east.coerceIn(-180.0, 179.999)) step 5
        if (lats.count() * lons.count() > max) return emptyList()
        return lats.flatMap { lat -> lons.map { lon -> name(lon, lat) } }
    }

    /** Like [inArea] for normalized Web Mercator coordinates (0..1, y down), as the map draws them. */
    fun inMercator(minX: Double, minY: Double, maxX: Double, maxY: Double, max: Int = 12): List<String> =
        inArea(lat(maxY), minX * 360 - 180, lat(minY), maxX * 360 - 180, max)

    /** "5–10° E, 45–50° N" */
    fun area(name: String): String {
        if (!isName(name)) return name
        val (lon, lat) = name.split('_')
        return "${span(lon, 'E', 'W')}, ${span(lat, 'N', 'S')}"
    }

    // The corner is the western/southern edge: W10 covers 5–10° W, E10 covers 10–15° E
    private fun span(edge: String, plus: Char, minus: Char): String {
        val v = edge.drop(1).toInt()
        return if (edge[0] == plus) "$v–${v + 5}° $plus" else "${v - 5}–$v° $minus"
    }

    private fun cell(deg: Double) = floor(deg / 5).toInt() * 5
    private fun lat(mercY: Double) = atan(sinh(PI * (1 - 2 * mercY))) * 180 / PI
    private fun name(lon: Int, lat: Int) = "${if (lon >= 0) 'E' else 'W'}${abs(lon)}_${if (lat >= 0) 'N' else 'S'}${abs(lat)}"
}

/** Which routing files exist, their approximate size, and which ones a country needs (assets/brouter/regions.txt). */
class RoutingRegions(private val sizesMb: Map<String, Int>, val regions: List<Region>) {
    data class Region(val name: String, val tiles: List<String>)

    fun exists(tile: String) = tile in sizesMb
    fun mb(tile: String): Int = sizesMb[tile] ?: 0
    fun mb(tiles: Collection<String>): Int = tiles.sumOf(::mb)

    /** Countries in a tile, for its line in the list: "Austria, Germany, Italy …". */
    fun places(tile: String, max: Int = 3): String {
        val names = regions.filter { tile in it.tiles }.map { it.name }
        return names.take(max).joinToString(", ") + if (names.size > max) " …" else ""
    }

    /** Regions with [text] in their name, those starting with it first. */
    fun search(text: String): List<Region> {
        val t = text.trim()
        return regions.filter { it.name.contains(t, ignoreCase = true) }.sortedBy { !it.name.startsWith(t, ignoreCase = true) }
    }

    companion object {
        fun parse(text: String): RoutingRegions {
            val sizes = HashMap<String, Int>(); val regions = ArrayList<Region>()
            for (line in text.lineSequence()) when {
                line.startsWith("tile ") -> line.split(' ').let { sizes[it[1]] = it[2].toInt() }
                line.startsWith("region ") -> line.removePrefix("region ").split('|').let { regions += Region(it[0], it[1].split(' ')) }
            }
            return RoutingRegions(sizes, regions)
        }
    }
}
