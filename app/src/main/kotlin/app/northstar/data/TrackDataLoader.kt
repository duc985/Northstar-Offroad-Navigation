package app.northstar.data

import android.util.Log
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.Track
import app.northstar.core.nav.ElevationProfile
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.MapNode
import app.northstar.core.nav.MapWay
import app.northstar.core.nav.NavigationEngine
import app.northstar.core.nav.Roundabout
import app.northstar.core.nav.RoundaboutFinder
import app.northstar.core.nav.TrackSurface
import app.northstar.core.nav.simplifyIndices
import org.mapsforge.core.model.Tile
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.layer.hills.DemFolder
import org.mapsforge.map.datastore.MapDataStore
import org.mapsforge.map.datastore.Way
import org.mapsforge.map.elevation.ElevationAPI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor

/**
 * Map- and terrain-derived data for one track (computed in the background, direction independent).
 * [elevationFromDem]: the GPX had no elevations, they come from the terrain data (a surface model: trees and
 * buildings count as height, so climb in flat country is overstated).
 */
class TrackData(val track: Track, val fuel: List<FuelStation>, val surface: TrackSurface?, val elevation: ElevationProfile?, val elevationFromDem: Boolean = false)

/**
 * Reads what the offline map knows about the surroundings of a track: fuel stations, the ways the
 * track runs on (surface) and gates/barriers/fords. Elevation comes from the GPX file or, if missing,
 * from the elevation data folder (DEM, *.hgt).
 */
object TrackDataLoader {
    private const val TAG = "TrackDataLoader"
    private const val TILE_ZOOM: Byte = 14 // ≈ 2.4 km tiles at 45°
    private const val TILE_SIZE = 256
    private const val RING_REACH_M = 250.0
    private const val EARTH_CIRCUMFERENCE_M = 40_075_016.7

    /** Tags the analysis of surface, obstacles and roundabouts needs – everything else is dropped to keep memory low. */
    private val WAY_TAGS = setOf("highway", "surface", "tracktype", "ford", "oneway", "access")

    /**
     * Reads the corridor along [track]. [ensureActive] is called per tile so a cancelled load (the rider
     * switched tracks) stops early instead of running to the end in parallel with the next one.
     */
    fun load(track: Track, store: MapDataStore, dem: DemFolder?, ensureActive: () -> Unit = {}): TrackData {
        val t0 = System.currentTimeMillis()
        val ways = ArrayList<MapWay>()
        val nodes = ArrayList<MapNode>()
        val fuel = ArrayList<FuelStation>()
        val seenFuel = HashSet<Long>()
        fun addFuel(lat: Double, lon: Double, name: String?) {
            // ~100 m grid key: the same station from neighbouring tiles / as point and area counts once
            val key = (lat * 1e3).toLong() * 1_000_003L + (lon * 1e3).toLong()
            if (seenFuel.add(key)) fuel += FuelStation(lat, lon, name)
        }
        val corridor = tilesAlong(track)
        readCorridor(corridor, store, ensureActive, ways, nodes, ::addFuel)
        // Fuel stations further out (up to the fuel radius). With the ways: one station in six is only an area in the
        // map, without a point. Nothing else is kept of that wide strip.
        val inner = corridor.toHashSet()
        for (tile in tilesAlong(track, NavigationEngine.FUEL_OFFSET_M)) {
            if (tile in inner) continue
            ensureActive()
            val result = runCatching { store.readMapData(tile) }.getOrNull() ?: continue
            for (p in result.pois) if (p.tags.any { it.key == "amenity" && it.value == "fuel" }) {
                addFuel(p.position.latitude, p.position.longitude, p.tags.firstOrNull { it.key == "name" }?.value)
            }
            for (w in result.ways) addFuelArea(w, ::addFuel)
        }
        ensureActive()
        val rings = runCatching { RoundaboutFinder.find(ways) }.onFailure { Log.w(TAG, "roundabouts failed", it) }.getOrDefault(emptyList())
        val surface = runCatching { TrackSurface(track, ways, nodes, rings) }.onFailure { Log.w(TAG, "surface failed", it) }.getOrNull()
        val fromGpx = ElevationProfile.fromGpx(track)
        val elevation = fromGpx ?: dem?.let { demProfile(track, it) }
        Log.i(TAG, "track data: ${fuel.size} fuel, ${ways.size} ways, ${nodes.size} nodes, elevation=${elevation != null} in ${System.currentTimeMillis() - t0} ms")
        return TrackData(track, fuel, surface, elevation, elevationFromDem = fromGpx == null && elevation != null)
    }

    /** Only the surface along [track], for tracks that are shown but not followed; null if it can't be told. */
    fun loadSurface(track: Track, store: MapDataStore, ensureActive: () -> Unit = {}): TrackSurface? {
        val t0 = System.currentTimeMillis()
        val ways = ArrayList<MapWay>()
        readCorridor(tilesAlong(track), store, ensureActive, ways, ArrayList()) { _, _, _ -> }
        return runCatching { TrackSurface(track, ways, emptyList()) }.onFailure { Log.w(TAG, "surface failed", it) }.getOrNull()
            .also { Log.i(TAG, "surface: ${(track.lengthMeters / 1000).toInt()} km, ${ways.size} ways in ${System.currentTimeMillis() - t0} ms") }
    }

    /** The roundabouts around [p]. */
    fun roundaboutsAt(p: GeoPoint, store: MapDataStore): List<Roundabout> {
        val size = MercatorProjection.getMapSize(TILE_ZOOM, TILE_SIZE)
        // One may lie across the edge of a tile
        val dLat = RING_REACH_M / 111_195.0; val dLon = dLat / cos(Math.toRadians(p.lat))
        fun x(lon: Double) = floor(MercatorProjection.longitudeToPixelX(lon, size) / TILE_SIZE).toInt()
        fun y(lat: Double) = floor(MercatorProjection.latitudeToPixelY(lat, size) / TILE_SIZE).toInt()
        val tiles = (x(p.lon - dLon)..x(p.lon + dLon)).flatMap { x -> (y(p.lat + dLat)..y(p.lat - dLat)).map { y -> Tile(x, y, TILE_ZOOM, TILE_SIZE) } }
        val ways = ArrayList<MapWay>()
        readCorridor(tiles, store, {}, ways, ArrayList()) { _, _, _ -> }
        return RoundaboutFinder.find(ways)
    }

    private fun readCorridor(
        tiles: List<Tile>, store: MapDataStore, ensureActive: () -> Unit,
        ways: MutableList<MapWay>, nodes: MutableList<MapNode>, addFuel: (lat: Double, lon: Double, name: String?) -> Unit,
    ) {
        for (tile in tiles) {
            ensureActive()
            val result = runCatching { store.readMapData(tile) }.getOrNull() ?: continue
            for (p in result.pois) {
                val tags = p.tags.associate { it.key to it.value }
                if (tags["amenity"] == "fuel") {
                    addFuel(p.position.latitude, p.position.longitude, tags["name"])
                } else if (tags.containsKey("barrier") || tags.containsKey("ford")) {
                    nodes += MapNode(p.position.latitude, p.position.longitude, tags)
                }
            }
            for (w in result.ways) {
                if (addFuelArea(w, addFuel)) continue
                if (w.tags.none { it.key == "highway" || it.key == "ford" }) continue
                val tags = w.tags.filter { it.key in WAY_TAGS }.associate { it.key to it.value }
                for (part in w.latLongs) {
                    if (part.size < 2) continue
                    ways += MapWay(DoubleArray(part.size) { part[it].latitude }, DoubleArray(part.size) { part[it].longitude }, tags)
                }
            }
        }
    }

    /** Fuel stations are often mapped as areas, not points: adds [w] at its middle if it is one. */
    private fun addFuelArea(w: Way, addFuel: (lat: Double, lon: Double, name: String?) -> Unit): Boolean {
        if (w.tags.none { it.key == "amenity" && it.value == "fuel" }) return false
        w.latLongs.firstOrNull()?.takeIf { it.isNotEmpty() }?.let { ring ->
            addFuel(ring.sumOf { it.latitude } / ring.size, ring.sumOf { it.longitude } / ring.size, w.tags.firstOrNull { it.key == "name" }?.value)
        }
        return true
    }

    /** Zoom-14 tiles covering a corridor of ±1 tile around the track – or at least [radiusM] wide on each side. */
    internal fun tilesAlong(track: Track, radiusM: Double? = null): List<Tile> {
        val idx = simplifyIndices(track.points, 200.0)
        val mapSize = MercatorProjection.getMapSize(TILE_ZOOM, TILE_SIZE)
        val set = LinkedHashSet<Long>()
        fun add(lat: Double, lon: Double) {
            val tx = floor(MercatorProjection.longitudeToPixelX(lon, mapSize) / TILE_SIZE).toLong()
            val ty = floor(MercatorProjection.latitudeToPixelY(lat, mapSize) / TILE_SIZE).toLong()
            // Tiles are square in Mercator: ≈ 2.45 km × cos(latitude) on each side at zoom 14
            val ring = radiusM?.let { ceil(it / (EARTH_CIRCUMFERENCE_M * cos(Math.toRadians(lat)) / (1 shl TILE_ZOOM.toInt()))).toLong() } ?: 1L
            for (dx in -ring..ring) for (dy in -ring..ring) set += ((tx + dx) shl 32) or ((ty + dy) and 0xffffffffL)
        }
        // also intermediate points every ~1 km so long simplified segments are covered
        for (j in 0 until idx.size - 1) {
            val a = track.points[idx[j]]; val b = track.points[idx[j + 1]]
            val km = kotlin.math.hypot((b.lat - a.lat) * 111.32, (b.lon - a.lon) * 111.32 * cos(Math.toRadians(a.lat)))
            val steps = km.toInt().coerceAtLeast(1)
            for (s in 0 until steps) add(a.lat + (b.lat - a.lat) * s / steps, a.lon + (b.lon - a.lon) * s / steps)
        }
        track.points.last().let { add(it.lat, it.lon) }
        return set.map { Tile((it ushr 32).toInt(), (it and 0xffffffffL).toInt(), TILE_ZOOM, TILE_SIZE) }
    }

    private fun demProfile(track: Track, folder: DemFolder): ElevationProfile? = runCatching {
        val api = ElevationAPI(folder)
        val e = DoubleArray(track.points.size) { i ->
            val p = track.points[i]
            val v = api.getElevation(p.lat, p.lon)
            if (ElevationAPI.isValid(v)) v else Double.NaN
        }
        ElevationProfile.of(track, e)
    }.onFailure { Log.w(TAG, "DEM elevation failed", it) }.getOrNull()
}
