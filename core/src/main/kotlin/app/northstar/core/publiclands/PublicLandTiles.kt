package app.northstar.core.publiclands

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/**
 * US public land overlays (module "US public lands"): which raster tiles to fetch and from where. Tiles use the usual
 * XYZ scheme in Web Mercator (EPSG:3857), 256 px per tile at 1×. Pure logic, no Android.
 */
enum class PublicLandLayer(
    /** Stable key: folder name of the offline cache and setting – never change it. */
    val key: String,
    val title: String,
    /** Zoom levels that are downloaded; above [maxZoom] the tiles are scaled up, below [minZoom] nothing is drawn. */
    val minZoom: Int,
    val maxZoom: Int,
    /** Pixel width of one tile image: 512 = sharp lines on high-density screens. */
    val tilePx: Int,
) {
    /**
     * USFS Motor Vehicle Use Map: roads and trails open to motor vehicles (dynamic map service, rendered per tile).
     * The service draws them only at 1:300,000 and closer, i.e. from zoom 11.
     */
    MVUM("mvum", "USFS Motor Vehicle Use Map", 11, 14, 512),

    /** BLM Surface Management Agency: who manages the land (BLM, USFS, NPS, state …); private land is left clear. */
    SMA("blm_sma", "BLM Surface Management", 6, 12, 256);

    /** URL of tile [x]/[y] at zoom [z]. */
    fun url(z: Int, x: Int, y: Int): String = when (this) {
        // Cached service: tiles are fetched as they are (rows = y, columns = x)
        SMA -> "https://gis.blm.gov/arcgis/rest/services/lands/BLM_Natl_SMA_Cached_without_PriUnk/MapServer/tile/$z/$y/$x"
        // Dynamic service: one image per tile, its exact Web Mercator box; layers 1 and 2 = MVUM roads and trails
        MVUM -> {
            val b = PublicLandTiles.bounds3857(z, x, y)
            "https://apps.fs.usda.gov/arcx/rest/services/EDW/EDW_MVUM_02/MapServer/export" +
                "?bbox=${fmt(b[0])},${fmt(b[1])},${fmt(b[2])},${fmt(b[3])}&bboxSR=3857&imageSR=3857" +
                "&size=$tilePx,$tilePx&dpi=${96 * tilePx / 256}&format=png32&transparent=true&layers=show:1,2&f=image"
        }
    }

    companion object {
        fun byKey(key: String): PublicLandLayer? = entries.firstOrNull { it.key == key }
    }
}

private fun fmt(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

/** One tile of the XYZ scheme. */
data class TileKey(val z: Int, val x: Int, val y: Int)

/** Area in degrees (south < north; west < east, no date line crossing – the US overlays don't need it). */
data class LatLonBox(val south: Double, val west: Double, val north: Double, val east: Double)

object PublicLandTiles {
    /** Web Mercator half circumference in metres (EPSG:3857). */
    const val HALF_WORLD = 20037508.342789244

    /** A download asks first above this many tiles and refuses above [MAX_TILES]. */
    const val WARN_TILES = 2_000
    const val MAX_TILES = 12_000

    const val MAX_LAT = 85.05112878

    /** Normalized Mercator x (0..1) of a longitude. */
    fun mercX(lon: Double) = (lon + 180.0) / 360.0

    /** Normalized Mercator y (0 = north edge … 1 = south edge) of a latitude. */
    fun mercY(lat: Double): Double {
        val l = lat.coerceIn(-MAX_LAT, MAX_LAT) * PI / 180.0
        return (1.0 - ln(tan(l) + 1.0 / cos(l)) / PI) / 2.0
    }

    fun lon(mercX: Double) = mercX * 360.0 - 180.0
    fun lat(mercY: Double) = atan(sinh(PI * (1.0 - 2.0 * mercY))) * 180.0 / PI

    /** Tile column/row containing a normalized Mercator coordinate at zoom [z] (clamped to the world). */
    fun tileIndex(merc: Double, z: Int): Int {
        val n = 1 shl z
        return floor(merc * n).toInt().coerceIn(0, n - 1)
    }

    /** Box of tile [x]/[y] at [z] in EPSG:3857 metres: xmin, ymin, xmax, ymax. */
    fun bounds3857(z: Int, x: Int, y: Int): DoubleArray {
        val n = (1 shl z).toDouble()
        val size = 2 * HALF_WORLD / n
        val xmin = -HALF_WORLD + x * size
        val ymax = HALF_WORLD - y * size
        return doubleArrayOf(xmin, ymax - size, xmin + size, ymax)
    }

    /** Area in degrees of a normalized Mercator box. */
    fun box(minMercX: Double, minMercY: Double, maxMercX: Double, maxMercY: Double) = LatLonBox(
        south = lat(maxMercY.coerceIn(0.0, 1.0)), west = lon(minMercX.coerceIn(0.0, 1.0)),
        north = lat(minMercY.coerceIn(0.0, 1.0)), east = lon(maxMercX.coerceIn(0.0, 1.0)),
    )

    /** Tile range (x0..x1, y0..y1) covering [box] at zoom [z]. */
    fun range(box: LatLonBox, z: Int): IntArray = intArrayOf(
        tileIndex(mercX(box.west), z), tileIndex(mercY(box.north), z),
        tileIndex(mercX(box.east), z), tileIndex(mercY(box.south), z),
    )

    /** Number of tiles of [layer] covering [box] at all of its zoom levels. */
    fun count(layer: PublicLandLayer, box: LatLonBox): Long =
        (layer.minZoom..layer.maxZoom).sumOf { z ->
            val r = range(box, z)
            (r[2] - r[0] + 1).toLong() * (r[3] - r[1] + 1)
        }

    /** All tiles of [layer] covering [box], coarse zoom levels first (the overview is usable soonest). */
    fun tiles(layer: PublicLandLayer, box: LatLonBox): Sequence<TileKey> = sequence {
        for (z in layer.minZoom..layer.maxZoom) {
            val r = range(box, z)
            for (x in r[0]..r[2]) for (y in r[1]..r[3]) yield(TileKey(z, x, y))
        }
    }

    /**
     * The tile to draw for map zoom [mapZoom]: zoom levels above [PublicLandLayer.maxZoom] scale up the tiles of
     * maxZoom; below [PublicLandLayer.minZoom] nothing (null).
     */
    fun sourceZoom(layer: PublicLandLayer, mapZoom: Int): Int? =
        if (mapZoom < layer.minZoom) null else minOf(mapZoom, layer.maxZoom)

    /** Width and height of [box] in metres (east–west across its middle latitude, north–south). */
    fun sizeMeters(box: LatLonBox): DoubleArray {
        val midLat = (box.south + box.north) / 2 * PI / 180.0
        return doubleArrayOf((box.east - box.west) * M_PER_DEG * cos(midLat), (box.north - box.south) * M_PER_DEG)
    }

    private const val M_PER_DEG = 111_320.0

    /** Rough check that [box] touches the United States incl. Alaska and Hawaii – elsewhere the services have nothing. */
    fun touchesUs(box: LatLonBox): Boolean =
        US_AREAS.any { a -> box.south <= a.north && box.north >= a.south && box.west <= a.east && box.east >= a.west }

    private val US_AREAS = listOf(
        LatLonBox(24.0, -125.5, 49.5, -66.5), // lower 48
        LatLonBox(51.0, -180.0, 71.5, -129.5), // Alaska
        LatLonBox(18.5, -161.0, 22.5, -154.5), // Hawaii
    )
}
