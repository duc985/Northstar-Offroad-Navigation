package app.northstar.core.route

import app.northstar.core.GeoPoint
import kotlin.math.abs
import kotlin.math.floor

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

    /** The tiles in an area. */
    fun inArea(south: Double, west: Double, north: Double, east: Double): List<String> {
        if (!(south <= north && west <= east)) return emptyList()
        val lats = cell(south.coerceIn(-90.0, 89.999))..cell(north.coerceIn(-90.0, 89.999)) step 5
        val lons = cell(west.coerceIn(-180.0, 179.999))..cell(east.coerceIn(-180.0, 179.999)) step 5
        return lats.flatMap { lat -> lons.map { lon -> name(lon, lat) } }
    }

    /** The tiles on the straight line between two points: what a route most likely needs. */
    fun along(from: GeoPoint, to: GeoPoint): List<String> {
        val steps = (maxOf(abs(to.lat - from.lat), abs(to.lon - from.lon)) / 0.1).toInt() + 1
        return (0..steps).map { i ->
            val t = i.toDouble() / steps
            of(GeoPoint(from.lat + (to.lat - from.lat) * t, from.lon + (to.lon - from.lon) * t))
        }.distinct()
    }

    private fun cell(deg: Double) = floor(deg / 5).toInt() * 5
    private fun name(lon: Int, lat: Int) = "${if (lon >= 0) 'E' else 'W'}${abs(lon)}_${if (lat >= 0) 'N' else 'S'}${abs(lat)}"
}

/** Which routing files exist, their approximate size, and which ones a country needs (assets/brouter/regions.txt). */
class RoutingRegions(private val sizesMb: Map<String, Int>, val regions: List<Region>) {
    data class Region(val name: String, val tiles: List<String>)

    fun exists(tile: String) = tile in sizesMb
    fun mb(tile: String): Int = sizesMb[tile] ?: 0
    fun mb(tiles: Collection<String>): Int = tiles.sumOf(::mb)

    /**
     * The files a map needs: those of the country it is named after, else all in its [bounds] (minLat, minLon, maxLat,
     * maxLon). The country is tried first because the box around Norway or Poland takes in a lot of its neighbours. A file the
     * box only just touches is left out: maps reach a little beyond their region, and one file can be 200 MB.
     */
    fun forMap(mapName: String, bounds: DoubleArray): List<String> {
        val box = RoutingTiles.inArea(bounds[0], bounds[1], bounds[2], bounds[3]).filter(::exists)
        val key = key(mapName)
        // Within the box: "Georgia" is a country and a US state
        return regions.filter { key(it.name) == key }.map { r -> r.tiles.filter { it in box } }.maxByOrNull { it.size }
            ?.takeIf { it.isNotEmpty() } ?: inside(bounds).filter(::exists)
    }

    private fun inside(b: DoubleArray): List<String> {
        val lat = minOf(EDGE, (b[2] - b[0]) / 4); val lon = minOf(EDGE, (b[3] - b[1]) / 4)
        return RoutingTiles.inArea(b[0] + lat, b[1] + lon, b[2] - lat, b[3] - lon)
    }

    private fun key(name: String) = name.removePrefix("USA: ").filter { it.isLetter() }.lowercase()

    companion object {
        /** Degrees. */
        private const val EDGE = 0.25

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
