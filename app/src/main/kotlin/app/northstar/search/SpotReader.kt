package app.northstar.search

import app.northstar.core.search.NamedPlace
import app.northstar.core.search.SpotElement
import app.northstar.core.search.SpotInfo
import app.northstar.core.search.SpotLookup
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Tag
import org.mapsforge.map.datastore.MapDataStore
import org.mapsforge.map.datastore.MapReadResult

/**
 * Reads the installed maps around one point and has `:core` describe it ([SpotLookup]): nearest street, town and
 * what stands there. Offline; call it in the background.
 */
class SpotReader(private val store: MapDataStore) {

    /** null: no installed map covers the point. */
    fun read(lat: Double, lon: Double, ensureActive: () -> Unit = {}): SpotInfo? {
        // Roads and POIs: the zoom-14 tiles around (~2.5 km each); towns and villages: zoom 10 (~40 km)
        val near = mapBlock(lat, lon, 14, 1).let { (ul, lr) -> runCatching { store.readMapData(ul, lr) }.getOrNull() }
        ensureActive()
        val region = mapBlock(lat, lon, 10, 1).let { (ul, lr) -> runCatching { store.readPoiData(ul, lr) }.getOrNull() }
        ensureActive()
        if (near == null && region == null) return null
        val info = SpotLookup.describe(lat, lon, near?.let { points(it) + lines(it) }.orEmpty(), region?.let(::points).orEmpty())
        return info.takeUnless { it.isEmpty }
    }

    /** The place whose symbol the map draws exactly at this point; null if it is nothing worth telling. */
    fun placeAt(lat: Double, lon: Double): NamedPlace? {
        // The tile and its neighbours: an area can have its middle, and so its symbol, in the next one
        val r = mapBlock(lat, lon, 14, 1).let { (ul, lr) -> store.readMapData(ul, lr) } ?: return null
        return SpotLookup.placeAt(lat, lon, points(r) + lines(r))
    }

    private fun points(r: MapReadResult) = r.pois.map { element(it.tags, listOf(it.position)) }

    private fun lines(r: MapReadResult) = r.ways.flatMap { w -> w.latLongs.filter { it.isNotEmpty() }.map { element(w.tags, it.asList()) } }

    private fun element(tags: List<Tag>, line: List<LatLong>) = SpotElement(
        tags.associate { it.key to it.value }, DoubleArray(line.size) { line[it].latitude }, DoubleArray(line.size) { line[it].longitude },
    )
}
