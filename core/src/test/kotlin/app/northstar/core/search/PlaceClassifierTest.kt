package app.northstar.core.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaceClassifierTest {

    @Test
    fun `kinds and weights from tags`() {
        assertEquals(NamedPlace("Vught", "town", 1.0, 2.0, 1), PlaceClassifier.fromTags(mapOf("place" to "town", "name" to "Vught"), 1.0, 2.0))
        assertEquals("street", PlaceClassifier.fromTags(mapOf("highway" to "residential", "name" to "Taalstraat"), 0.0, 0.0)?.kind)
        // Guest houses count as hotels for the category button
        assertEquals("hotel", PlaceClassifier.fromTags(mapOf("tourism" to "guest_house", "name" to "B&B"), 0.0, 0.0)?.kind)
    }

    @Test
    fun `unnamed category POIs get a label, other unnamed things are skipped`() {
        assertEquals("Fuel station", PlaceClassifier.fromTags(mapOf("amenity" to "fuel"), 0.0, 0.0)?.name)
        assertEquals("Shell", PlaceClassifier.fromTags(mapOf("amenity" to "fuel", "brand" to "Shell"), 0.0, 0.0)?.name)
        assertEquals("fuel", PlaceClassifier.fromTags(mapOf("amenity" to "fuel"), 0.0, 0.0)?.kind)
        assertNull(PlaceClassifier.fromTags(mapOf("highway" to "track"), 0.0, 0.0))
        assertNull(PlaceClassifier.fromTags(mapOf("name" to "x".repeat(200)), 0.0, 0.0))
    }

    @Test
    fun `distance labels`() {
        assertEquals("350 m", distanceLabel(347.0))
        assertEquals("2.4 km", distanceLabel(2380.0))
        assertEquals("17 km", distanceLabel(16_800.0))
    }
}
