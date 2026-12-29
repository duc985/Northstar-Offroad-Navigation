package app.northstar.search

import app.northstar.core.search.SearchCategory
import app.northstar.testing.FakeStore
import app.northstar.testing.poi
import org.mapsforge.core.model.BoundingBox
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MapSearchTest {
    private val box = BoundingBox(45.4, 13.4, 46.9, 16.6)
    private val store = FakeStore(box, pois = {
        listOf(
            poi(46.03, 14.5, "shop" to "car", "name" to "Cars"), poi(46.2, 14.5, "shop" to "motorcycle", "name" to "Moto"),
            poi(46.02, 14.5, "amenity" to "restaurant", "name" to "Inn"), poi(46.2, 14.5, "amenity" to "restaurant", "name" to "Far inn"),
        )
    })

    @Test
    fun `a motorcycle dealer from further away comes before the car dealer nearby`() =
        assertEquals(listOf("Moto", "Cars"), MapSearch(store).nearest(SearchCategory.WORKSHOP, 46.0, 14.5).map { it.place.name })

    @Test
    fun `a cancelled search stops`() {
        assertFailsWith<IllegalStateException> { MapSearch(store).nearest(SearchCategory.RESTAURANT, 46.0, 14.5) { error("cancelled") } }
    }
}
