package app.northstar.routing

import android.util.Log
import app.northstar.core.GeoPoint
import app.northstar.core.route.StopPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.mapsforge.core.model.Tile
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.datastore.MapDataStore
import kotlin.math.floor

/**
 * Is the rider at a fuel station or car park? Reads them from the installed maps, only for the tiles around the
 * position and in the background; the answer is false until they are read. Without a map (or with the screen closed)
 * nothing is read and rerouting simply works as ever.
 */
object StopFinder {
    private const val ZOOM: Byte = 15 // ≈ 1.2 km tiles at 45°, more than any radius of StopPlace
    private const val TILE_SIZE = 256

    /** The open maps, set by the map screen. */
    @Volatile var store: MapDataStore? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wanted: Pair<Int, Int>? = null
    @Volatile private var loaded: Pair<Pair<Int, Int>, List<StopPlace>>? = null

    fun isAtStop(p: GeoPoint): Boolean {
        val tile = tileAt(p)
        val have = loaded
        if (have?.first == tile) return have.second.any { it.isNear(p) }
        val s = store
        if (s != null && (wanted != tile || job?.isActive != true)) {
            wanted = tile
            job?.cancel()
            job = scope.launch { loaded = tile to read(s, tile) }
        }
        return false
    }

    /** All stops of the tile and the eight around it. */
    internal fun read(store: MapDataStore, tile: Pair<Int, Int>): List<StopPlace> {
        val found = ArrayList<StopPlace>()
        val max = (1 shl ZOOM.toInt()) - 1
        for (x in tile.first - 1..tile.first + 1) for (y in tile.second - 1..tile.second + 1) {
            if (x !in 0..max || y !in 0..max) continue
            val r = runCatching { store.readMapData(Tile(x, y, ZOOM, TILE_SIZE)) }
                .onFailure { Log.w("StopFinder", "reading the map failed", it) }.getOrNull() ?: continue
            for (p in r.pois) for (t in p.tags) StopPlace.of(t.key, t.value, listOf(GeoPoint(p.position.latitude, p.position.longitude)))?.let { found += it }
            for (w in r.ways) for (t in w.tags) {
                val ring = w.latLongs.firstOrNull() ?: continue
                StopPlace.of(t.key, t.value, ring.map { GeoPoint(it.latitude, it.longitude) })?.let { found += it }
            }
        }
        return found
    }

    internal fun tileAt(p: GeoPoint): Pair<Int, Int> {
        val size = MercatorProjection.getMapSize(ZOOM, TILE_SIZE)
        return floor(MercatorProjection.longitudeToPixelX(p.lon, size) / TILE_SIZE).toInt() to floor(MercatorProjection.latitudeToPixelY(p.lat, size) / TILE_SIZE).toInt()
    }
}
