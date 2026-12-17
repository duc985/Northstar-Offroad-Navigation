package app.northstar.core.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapPoiCategoryTest {
    @Test
    fun `tags find their category`() {
        assertEquals(MapPoiCategory.FUEL, MapPoiCategory.of("amenity", "fuel"))
        assertEquals(MapPoiCategory.WORKSHOP, MapPoiCategory.of("shop", "motorcycle"))
        assertEquals(MapPoiCategory.SHOPS, MapPoiCategory.of("shop", "bakery"))
        assertEquals(MapPoiCategory.LODGING, MapPoiCategory.of("building", "hotel"))
        assertEquals(MapPoiCategory.VIEWPOINT, MapPoiCategory.of("tourism", "viewpoint"))
        assertEquals(MapPoiCategory.EMERGENCY, MapPoiCategory.of("emergency", "defibrillator"))
        for ((k, v) in listOf("emergency" to "no", "highway" to "track", "natural" to "peak", "place" to "village", "building" to "yes", "amenity" to "place_of_worship"))
            assertNull(MapPoiCategory.of(k, v), "$k=$v")
    }

    @Test
    fun `defaults for a motorcycle trip and saved names`() {
        assertEquals(
            setOf(MapPoiCategory.FUEL, MapPoiCategory.WORKSHOP, MapPoiCategory.LODGING, MapPoiCategory.FOOD, MapPoiCategory.WATER, MapPoiCategory.VIEWPOINT),
            MapPoiCategory.DEFAULT,
        )
        assertEquals(setOf(MapPoiCategory.FUEL), MapPoiCategory.fromNames(listOf("FUEL", "GONE")))
    }
}
