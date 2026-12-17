package app.northstar.map

import app.northstar.core.search.MapPoiCategory
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Tag
import org.mapsforge.core.model.Tile
import org.mapsforge.map.datastore.MapDataStore
import org.mapsforge.map.datastore.MapReadResult

/**
 * Options "Map POIs" and its categories: the map is rendered from this wrapper, which drops the point POIs of the
 * [hidden] categories (and strips those tags from areas and buildings, which carry the same symbols). Done on the data,
 * not via theme groups: Elevate's "car" group also holds the road numbers. Place and landscape names, barriers, access
 * markings and everything Northstar reads along the track (fuel stations for the nav panel) are not affected – that
 * reads the unfiltered store.
 */
class PoiHidingDataStore(private val inner: MapDataStore, private val hidden: Set<MapPoiCategory>) : MapDataStore() {

    private fun hides(t: Tag) = MapPoiCategory.of(t.key, t.value)?.let { it in hidden } == true

    private fun filter(r: MapReadResult?): MapReadResult? {
        if (r == null) return null
        // The reader hands out fresh mutable lists per request
        runCatching {
            r.pois.removeAll { poi ->
                // A café in a hotel keeps the symbol of the category that is shown; nothing left of it = gone
                poi.tags.any(::hides) && run {
                    poi.tags.removeAll(::hides)
                    poi.tags.none { it.key in OWN_KEYS || MapPoiCategory.of(it.key, it.value) != null }
                }
            }
            for (w in r.ways) {
                // building=hotel draws a bed symbol – keep it as a plain building
                val i = w.tags.indexOfFirst { it.key == "building" && hides(it) }
                if (i >= 0) w.tags[i] = PLAIN_BUILDING
                // The same POIs mapped as areas or buildings: only the POI tag goes, the area itself stays
                if (w.tags.any(::hides)) w.tags.removeAll(::hides)
            }
        }
        return r
    }
    override fun readMapData(tile: Tile) = filter(inner.readMapData(tile))
    override fun readMapData(upperLeft: Tile, lowerRight: Tile) = filter(inner.readMapData(upperLeft, lowerRight))
    override fun readPoiData(tile: Tile) = filter(inner.readPoiData(tile))
    override fun readPoiData(upperLeft: Tile, lowerRight: Tile) = filter(inner.readPoiData(upperLeft, lowerRight))
    override fun readNamedItems(tile: Tile) = filter(inner.readNamedItems(tile))
    override fun readNamedItems(upperLeft: Tile, lowerRight: Tile) = filter(inner.readNamedItems(upperLeft, lowerRight))

    override fun boundingBox(): BoundingBox = inner.boundingBox()
    override fun close() = Unit // the inner store belongs to NorthstarMap
    override fun getDataTimestamp(tile: Tile) = inner.getDataTimestamp(tile)
    override fun startPosition(): LatLong? = inner.startPosition()
    override fun startZoomLevel(): Byte? = inner.startZoomLevel()
    override fun supportsTile(tile: Tile) = inner.supportsTile(tile)
    override fun supportsFullTile(tile: Tile) = inner.supportsFullTile(tile)
    override fun supportsArea(boundingBox: BoundingBox, zoomLevel: Byte) = inner.supportsArea(boundingBox, zoomLevel)
    override fun supportsFullArea(boundingBox: BoundingBox, zoomLevel: Byte) = inner.supportsFullArea(boundingBox, zoomLevel)

    companion object {
        private val PLAIN_BUILDING = Tag("building", "yes")
        /** A point with one of these is more than the hidden POI (a peak with a viewpoint, a gate with an info board). */
        private val OWN_KEYS = setOf(
            "place", "natural", "highway", "barrier", "railway", "mountain_pass", "man_made", "waterway", "public_transport", "aeroway",
            "amenity", "tourism", "shop", "leisure", "historic",
        )
    }
}
