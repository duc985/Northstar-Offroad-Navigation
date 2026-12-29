package app.northstar.core.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaceSearchTest {

    @Test
    fun `matching ignores case and accents`() {
        assertEquals(0, PlaceSearch.matchQuality("Königsberg", "konigsberg"))
        assertEquals(1, PlaceSearch.matchQuality("Hauptstraße", "haupt"))
        assertEquals(2, PlaceSearch.matchQuality("Sint-Michielsgestel", "michi"))
        assertEquals(3, PlaceSearch.matchQuality("Bahnhofstraße", "hof"))
        assertNull(PlaceSearch.matchQuality("Vught", "xyz"))
        assertNull(PlaceSearch.matchQuality("Vught", " "))
    }

    @Test
    fun `nearest of a category, one per spot`() {
        val items = listOf(
            NamedPlace("Shell", "fuel", 51.70, 5.30),
            NamedPlace("Esso", "fuel", 51.66, 5.30),
            NamedPlace("Esso", "fuel", 51.6602, 5.3001), // same station again (area)
            NamedPlace("Cafe Nord", "cafe", 51.651, 5.30),
        )
        val hits = PlaceSearch.nearest(items, setOf("fuel"), 51.65, 5.30)
        assertEquals(listOf("Esso", "Shell"), hits.map { it.place.name })
    }

    @Test
    fun `motorcycle dealers before car dealers, even further away`() {
        val c = SearchCategory.WORKSHOP
        val items = listOf(
            NamedPlace("Cars", "car dealer", 51.66, 5.30), NamedPlace("Moto far", "motorcycle dealer", 51.80, 5.30),
            NamedPlace("Moto", "motorcycle dealer", 51.70, 5.30), NamedPlace("Bakery", "shop", 51.65, 5.30),
        )
        assertEquals(listOf("Moto", "Moto far", "Cars"), PlaceSearch.nearest(items, c.kinds, 51.65, 5.30, first = c.first).map { it.place.name })
    }

    @Test
    fun `towns before streets, near before far, duplicates once`() {
        val items = listOf(
            NamedPlace("Vughterweg", "street", 51.70, 5.30, weight = 4),
            NamedPlace("Vught", "town", 51.65, 5.29, weight = 1),
            NamedPlace("Vughterweg", "street", 51.701, 5.301, weight = 4),
            NamedPlace("Vughterweg", "street", 52.50, 5.30, weight = 4),
        )
        val hits = PlaceSearch.search(items, "vught", 51.65, 5.30)
        assertEquals(listOf("Vught", "Vughterweg", "Vughterweg"), hits.map { it.place.name })
        assertEquals(51.70, hits[1].place.lat) // the near one, its neighbour piece dropped
        assertEquals(emptyList(), PlaceSearch.search(items, "v", 51.65, 5.30))
    }
}
