package app.northstar.fuel

import app.northstar.core.GeoPoint
import app.northstar.testing.FakeStore
import app.northstar.testing.poi
import app.northstar.testing.way
import org.mapsforge.core.model.BoundingBox
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FuelStationsTest {
    private val here = GeoPoint(46.0, 14.5)
    private val box = BoundingBox(45.4, 13.4, 46.9, 16.6)

    @Test
    fun `nearest fuel station of the map, other places and charging stations not`() {
        val store = FakeStore(box, pois = {
            listOf(
                poi(46.02, 14.5, "amenity" to "fuel", "brand" to "Petrol"), poi(46.2, 14.5, "amenity" to "fuel", "name" to "Far"),
                poi(46.001, 14.5, "amenity" to "charging_station"), poi(46.001, 14.5, "amenity" to "cafe"),
            )
        })
        val area = FuelStations.around(here, store)
        assertEquals(10_000.0, area.radiusM)
        assertEquals("Petrol", area.nearest(here)?.station?.name)
    }

    @Test
    fun `a station mapped only as an area counts, at its middle`() {
        val ring = listOf(46.01 to 14.5, 46.01 to 14.502, 46.012 to 14.502, 46.012 to 14.5)
        val n = FuelStations.around(here, FakeStore(box, ways = { listOf(way(ring, "amenity" to "fuel", "name" to "Area")) })).nearest(here)!!
        assertEquals("Area", n.station.name)
        assertEquals(46.011, n.station.lat, 1e-9); assertEquals(14.501, n.station.lon, 1e-9)
    }

    @Test
    fun `no map here, and a cancelled read`() {
        assertNull(FuelStations.around(GeoPoint(10.0, 10.0), FakeStore(box)).nearest(GeoPoint(10.0, 10.0)))
        assertFailsWith<IllegalStateException> { FuelStations.around(here, FakeStore(box)) { error("cancelled") } }
    }
}
