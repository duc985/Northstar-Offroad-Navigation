package app.northstar.search

import app.northstar.core.search.NamedPlace
import app.northstar.core.search.PlaceClassifier
import app.northstar.core.search.PlaceHit
import app.northstar.core.search.PlaceSearch
import app.northstar.core.search.SearchCategory
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Tag
import org.mapsforge.core.model.Tile
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.datastore.MapDataStore
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Offline search in the installed maps (the magnifier on the map). This class only reads the map: towns and
 * villages within ~100 km, streets and POIs within ~10 km of a point. Classifying and ranking is in
 * `:core` ([PlaceClassifier], [PlaceSearch]). No address server – house numbers only where the map has them.
 */
class MapSearch(private val store: MapDataStore) {
    private var cacheKey: Long? = null
    private var cache: List<NamedPlace> = emptyList()

    /** Places matching [query]. [ensureActive] is called per block so typing on cancels a running read. */
    @Synchronized
    fun search(query: String, lat: Double, lon: Double, ensureActive: () -> Unit = {}): List<PlaceHit> =
        PlaceSearch.search(around(lat, lon, ensureActive), query, lat, lon)

    /** The nearest places of one category (e.g. fuel stations), within ~10 km; further only for rare ones ([SearchCategory.reachM]). */
    @Synchronized
    fun nearest(category: SearchCategory, lat: Double, lon: Double, ensureActive: () -> Unit = {}): List<PlaceHit> =
        around(lat, lon, ensureActive).let { near ->
            // Rare ones not in sight: the points and areas of this category in a wider area
            val wide = category.first.isNotEmpty() && near.none { it.kind in category.first }
            val places = if (wide) near + readCategory(category, lat, lon, ensureActive) else near
            PlaceSearch.nearest(places, category.kinds, lat, lon, first = category.first)
        }

    private fun readCategory(category: SearchCategory, lat: Double, lon: Double, ensureActive: () -> Unit): List<NamedPlace> {
        val out = ArrayList<NamedPlace>()
        fun add(tags: List<Tag>, at: LatLong) {
            val t = tags.associate { it.key to it.value }
            if (category.matches(t)) PlaceClassifier.fromTags(t, at.latitude, at.longitude)?.let(out::add)
        }
        val tileM = MercatorProjection.calculateGroundResolution(lat, MercatorProjection.getMapSize(POI_ZOOM.toByte(), TILE_SIZE)) * TILE_SIZE
        rows(lat, lon, POI_ZOOM, ceil(category.reachM / tileM).toInt(), POI_ROWS) { a, b ->
            ensureActive()
            val r = runCatching { store.readMapData(a, b) }.getOrNull() ?: return@rows
            r.pois.forEach { add(it.tags, it.position) }
            r.ways.forEach { w -> w.latLongs.firstOrNull()?.takeIf { it.isNotEmpty() }?.let { add(w.tags, it[it.size / 2]) } }
        }
        return out
    }

    private fun around(lat: Double, lon: Double, ensureActive: () -> Unit): List<NamedPlace> {
        // Names around this spot are read once and reused while typing (~1 km grid)
        val key = (lat * 100).toLong() * 100_003L + (lon * 100).toLong()
        if (cacheKey != key) {
            cache = read(lat, lon, ensureActive)
            cacheKey = key
        }
        return cache
    }

    private fun read(lat: Double, lon: Double, ensureActive: () -> Unit): List<NamedPlace> {
        val out = ArrayList<NamedPlace>()
        fun add(tags: List<Tag>, lat: Double, lon: Double) {
            PlaceClassifier.fromTags(tags.associate { it.key to it.value }, lat, lon)?.let(out::add)
        }
        // Places: zoom-10 tiles (~40 km) – towns and villages are in the low zoom levels
        mapBlock(lat, lon, 10, 3).let { (ul, lr) ->
            ensureActive()
            runCatching { store.readPoiData(ul, lr) }.getOrNull()?.pois?.forEach { add(it.tags, it.position.latitude, it.position.longitude) }
        }
        // Streets: zoom-14 tiles (~2.5 km), read in rows so a cancel stops early
        val (ul, lr) = mapBlock(lat, lon, 14, 4)
        for (y in ul.tileY..lr.tileY) {
            ensureActive()
            val a = Tile(ul.tileX, y, 14, TILE_SIZE); val b = Tile(lr.tileX, y, 14, TILE_SIZE)
            // Named ways (streets, buildings)
            val r = runCatching { store.readNamedItems(a, b) }.getOrNull() ?: continue
            r.ways.forEach { w ->
                val part = w.latLongs.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return@forEach
                val mid = part[part.size / 2]
                add(w.tags, mid.latitude, mid.longitude)
            }
        }
        // All POIs, also without a name (fuel stations): most cafés and shops are only in the higher zoom levels
        rows(lat, lon, POI_ZOOM, 16, POI_ROWS) { a, b ->
            ensureActive()
            runCatching { store.readPoiData(a, b) }.getOrNull()?.pois?.forEach { add(it.tags, it.position.latitude, it.position.longitude) }
        }
        return out
    }

    /** The block of [mapBlock] in strips of [height] rows of tiles, so a cancel stops early. */
    private inline fun rows(lat: Double, lon: Double, zoom: Int, radius: Int, height: Int, read: (Tile, Tile) -> Unit) {
        val (ul, lr) = mapBlock(lat, lon, zoom, radius)
        for (y in ul.tileY..lr.tileY step height) read(Tile(ul.tileX, y, ul.zoomLevel, TILE_SIZE), Tile(lr.tileX, minOf(y + height - 1, lr.tileY), ul.zoomLevel, TILE_SIZE))
    }
}

/** From here on OpenAndroMaps has all points: cafés from 15, shops from 16. */
private const val POI_ZOOM = 16
private const val POI_ROWS = 4
private const val TILE_SIZE = 256

/** Tiles ±[radius] around the point at [zoom]: upper left and lower right. */
internal fun mapBlock(lat: Double, lon: Double, zoom: Int, radius: Int): Pair<Tile, Tile> {
    val z = zoom.toByte()
    val size = MercatorProjection.getMapSize(z, TILE_SIZE)
    val tx = floor(MercatorProjection.longitudeToPixelX(lon, size) / TILE_SIZE).toInt()
    val ty = floor(MercatorProjection.latitudeToPixelY(lat, size) / TILE_SIZE).toInt()
    val max = (1 shl zoom) - 1
    return Tile((tx - radius).coerceIn(0, max), (ty - radius).coerceIn(0, max), z, TILE_SIZE) to
        Tile((tx + radius).coerceIn(0, max), (ty + radius).coerceIn(0, max), z, TILE_SIZE)
}
