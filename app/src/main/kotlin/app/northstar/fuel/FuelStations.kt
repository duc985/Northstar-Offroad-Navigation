package app.northstar.fuel

import app.northstar.core.GeoPoint
import app.northstar.core.nav.FuelArea
import app.northstar.core.nav.FuelStation
import app.northstar.search.mapBlock
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Tag
import org.mapsforge.core.model.Tile
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.datastore.MapDataStore
import kotlin.math.ceil

/** Reads the fuel stations around a position from the installed maps, for "Nearest fuel" without a track. Call it in the background. */
object FuelStations {
    private const val ZOOM = 14 // ≈ 1.7 km tiles at 45°
    private const val TILE_SIZE = 256

    /** [ensureActive] is called per row of tiles, so a cancelled read stops early. */
    fun around(p: GeoPoint, store: MapDataStore, ensureActive: () -> Unit = {}): FuelArea = FuelArea.find(p) { read(p, it, store, ensureActive) }

    /** At least all stations within [radiusM]. With the ways: one station in six is only an area in the map, without a point. */
    private fun read(p: GeoPoint, radiusM: Double, store: MapDataStore, ensureActive: () -> Unit): List<FuelStation> {
        val tileM = MercatorProjection.calculateGroundResolution(p.lat, MercatorProjection.getMapSize(ZOOM.toByte(), TILE_SIZE)) * TILE_SIZE
        val (ul, lr) = mapBlock(p.lat, p.lon, ZOOM, ceil(radiusM / tileM).toInt() + 1)
        val out = ArrayList<FuelStation>()
        fun add(tags: List<Tag>, points: List<LatLong>) {
            if (points.isEmpty() || tags.none { it.key == "amenity" && it.value == "fuel" }) return
            fun tag(key: String) = tags.firstOrNull { it.key == key }?.value?.takeIf(String::isNotBlank)
            out += FuelStation(points.sumOf { it.latitude } / points.size, points.sumOf { it.longitude } / points.size, tag("name") ?: tag("brand") ?: tag("operator"))
        }
        for (y in ul.tileY..lr.tileY) {
            ensureActive()
            val row = runCatching { store.readMapData(Tile(ul.tileX, y, ul.zoomLevel, TILE_SIZE), Tile(lr.tileX, y, ul.zoomLevel, TILE_SIZE)) }.getOrNull() ?: continue
            for (poi in row.pois) add(poi.tags, listOf(poi.position))
            for (way in row.ways) add(way.tags, way.latLongs.firstOrNull()?.asList().orEmpty())
        }
        return out
    }
}
