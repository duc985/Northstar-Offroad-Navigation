package app.northstar.search

import app.northstar.core.search.NamedPlace
import app.northstar.core.search.PlaceClassifier
import app.northstar.core.search.PlaceHit
import app.northstar.core.search.PlaceSearch
import app.northstar.core.search.SearchCategory
import org.mapsforge.core.model.Tag
import org.mapsforge.core.model.Tile
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.datastore.MapDataStore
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

    /** The nearest places of one category (e.g. fuel stations), within ~10 km. */
    @Synchronized
    fun nearest(category: SearchCategory, lat: Double, lon: Double, ensureActive: () -> Unit = {}): List<PlaceHit> =
        PlaceSearch.nearest(around(lat, lon, ensureActive), setOf(category.kind), lat, lon)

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
        block(lat, lon, 10, 3).let { (ul, lr) ->
            ensureActive()
            runCatching { store.readPoiData(ul, lr) }.getOrNull()?.pois?.forEach { add(it.tags, it.position.latitude, it.position.longitude) }
        }
        // Streets and POIs: zoom-14 tiles (~2.5 km), read in rows so a cancel stops early
        val (ul, lr) = block(lat, lon, 14, 4)
        for (y in ul.tileY..lr.tileY) {
            ensureActive()
            val a = Tile(ul.tileX, y, 14, TILE_SIZE); val b = Tile(lr.tileX, y, 14, TILE_SIZE)
            // All POIs (fuel stations often have no name), named ways (streets, buildings)
            runCatching { store.readPoiData(a, b) }.getOrNull()?.pois?.forEach { add(it.tags, it.position.latitude, it.position.longitude) }
            val r = runCatching { store.readNamedItems(a, b) }.getOrNull() ?: continue
            r.ways.forEach { w ->
                val part = w.latLongs.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return@forEach
                val mid = part[part.size / 2]
                add(w.tags, mid.latitude, mid.longitude)
            }
        }
        return out
    }

    /** Tiles ±[radius] around the point at [zoom]. */
    private fun block(lat: Double, lon: Double, zoom: Int, radius: Int): Pair<Tile, Tile> {
        val z = zoom.toByte()
        val size = MercatorProjection.getMapSize(z, TILE_SIZE)
        val tx = floor(MercatorProjection.longitudeToPixelX(lon, size) / TILE_SIZE).toInt()
        val ty = floor(MercatorProjection.latitudeToPixelY(lat, size) / TILE_SIZE).toInt()
        val max = (1 shl zoom) - 1
        return Tile((tx - radius).coerceIn(0, max), (ty - radius).coerceIn(0, max), z, TILE_SIZE) to
            Tile((tx + radius).coerceIn(0, max), (ty + radius).coerceIn(0, max), z, TILE_SIZE)
    }

    private companion object {
        const val TILE_SIZE = 256
    }
}
