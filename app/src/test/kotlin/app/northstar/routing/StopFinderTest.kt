package app.northstar.routing

import app.northstar.core.GeoPoint
import app.northstar.testing.FakeStore
import app.northstar.testing.poi
import app.northstar.testing.way
import org.mapsforge.core.model.BoundingBox
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StopFinderTest {
    @Test
    fun `fuel station point and car park area are found, other places not`() {
        val store = FakeStore(BoundingBox(45.4, 13.4, 46.9, 16.6),
            pois = { mutableListOf(poi(46.0, 14.5, "amenity" to "fuel"), poi(46.01, 14.5, "amenity" to "cafe")) },
            ways = { mutableListOf(way(listOf(46.02 to 14.5, 46.02 to 14.501, 46.021 to 14.501, 46.02 to 14.5), "amenity" to "parking")) },
        )
        val stops = StopFinder.read(store, StopFinder.tileAt(GeoPoint(46.0, 14.5)))
        assertTrue(stops.any { it.isNear(GeoPoint(46.0005, 14.5)) })
        assertTrue(stops.any { it.isNear(GeoPoint(46.0202, 14.5005)) })
        assertFalse(stops.any { it.isNear(GeoPoint(46.01, 14.5)) })
    }
}
