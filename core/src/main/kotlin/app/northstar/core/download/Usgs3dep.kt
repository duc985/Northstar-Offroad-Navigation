package app.northstar.core.download

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * USGS 3DEP elevation (public domain) for the USA: the 1 arc second product (~30 m, the same grid as SRTM 1"), but
 * a bare-earth model from lidar and survey data – no tree canopy, no voids. One GeoTIFF per 1° tile, 20–60 MB,
 * converted on the device to an SRTM-style .hgt ([app.northstar.core.dem.GeoTiffDem]).
 *
 * 3DEP names a tile by its north-west corner (n40w106 = 39..40°N, 106..105°W), SRTM by its south-west corner
 * (N39W106): [url] takes the SRTM name. Outside [covers] nothing is asked; a tile inside without data (sea,
 * Canada/Mexico) answers 404 and keeps SRTM.
 */
object Usgs3dep {
    const val BASE_URL = "https://prd-tnm.s3.amazonaws.com/StagedProducts/Elevation/1/TIFF/current/"

    /** Largest file accepted (the biggest 1" tiles are ~60 MB). */
    const val MAX_BYTES = 150_000_000L

    /** Rough areas with 3DEP 1" data, as south-west tile corners: minLat, minLon, maxLat, maxLon (inclusive). */
    private val AREAS = listOf(
        intArrayOf(24, -125, 49, -67),   // lower 48
        intArrayOf(51, -180, 71, -130),  // Alaska
        intArrayOf(51, 172, 52, 179),    // Aleutians west of 180°
        intArrayOf(18, -161, 22, -155),  // Hawaii
        intArrayOf(17, -68, 18, -65),    // Puerto Rico, Virgin Islands
    )

    /** Whether the SRTM-named tile (e.g. N39W106) lies where 3DEP has data. */
    fun covers(tile: String): Boolean {
        val (lat, lon) = corner(tile) ?: return false
        return AREAS.any { lat in it[0]..it[2] && lon in it[1]..it[3] }
    }

    /** Download address of the SRTM-named tile, e.g. N39W106 → …/n40w106/USGS_1_n40w106.tif. */
    fun url(tile: String): String {
        val (lat, lon) = requireNotNull(corner(tile)) { "bad tile name $tile" }
        val north = lat + 1
        val name = (if (north >= 0) "n" else "s") + "%02d".format(Locale.ROOT, abs(north)) +
            (if (lon >= 0) "e" else "w") + "%03d".format(Locale.ROOT, abs(lon))
        return "$BASE_URL$name/USGS_1_$name.tif"
    }

    /** Tiles of the box that only 3DEP has: Alaska north of SRTM's 60°N limit. */
    fun tilesBeyondSrtm(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double): List<String> {
        val out = ArrayList<String>()
        for (la in floor(minLat).toInt().coerceAtLeast(60)..floor(maxLat).toInt().coerceAtMost(89)) {
            for (lo in floor(minLon).toInt().coerceAtLeast(-180)..floor(maxLon).toInt().coerceAtMost(179)) {
                val name = DemTiles.nameFor(la + 0.5, lo + 0.5)
                if (covers(name)) out += name
            }
        }
        return out
    }

    /** South-west corner of an SRTM tile name, null if it is none. */
    fun corner(tile: String): Pair<Int, Int>? {
        val m = NAME.matchEntire(tile) ?: return null
        val lat = m.groupValues[2].toInt() * (if (m.groupValues[1] == "S") -1 else 1)
        val lon = m.groupValues[4].toInt() * (if (m.groupValues[3] == "W") -1 else 1)
        return if (lat in -90..89 && lon in -180..179) lat to lon else null
    }

    private val NAME = Regex("([NS])(\\d{2})([EW])(\\d{3})")
}
