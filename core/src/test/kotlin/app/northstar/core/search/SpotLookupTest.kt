package app.northstar.core.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpotLookupTest {
    private val lat = 46.0
    private val lon = 14.0
    private val m = 1 / 111_195.0 // degrees of latitude per metre

    private fun point(northM: Double, vararg tags: Pair<String, String>) =
        SpotElement(mapOf(*tags), doubleArrayOf(lat + northM * m), doubleArrayOf(lon))

    /** An east-west road [northM] metres north, its corner points 2 km away on both sides. */
    private fun road(northM: Double, vararg tags: Pair<String, String>) = SpotElement(
        mapOf("highway" to "residential", *tags), doubleArrayOf(lat + northM * m, lat + northM * m), doubleArrayOf(lon - 0.026, lon + 0.026),
    )

    @Test
    fun `nearest road counts by its line, not its corner points`() {
        val info = SpotLookup.describe(lat, lon, listOf(road(300.0, "name" to "Far Road"), road(25.0, "name" to "Mill Lane"), road(5.0)), emptyList())
        assertEquals("Mill Lane", info.street)
        assertEquals(25.0, info.streetM, 0.5)
    }

    @Test
    fun `a road without a name goes by its number, a far one is not told`() {
        assertEquals("B 308", SpotLookup.describe(lat, lon, listOf(road(10.0, "ref" to "B 308")), emptyList()).street)
        assertNull(SpotLookup.describe(lat, lon, listOf(road(2_500.0, "name" to "Elsewhere")), emptyList()).street)
    }

    @Test
    fun `house number only right at the spot`() {
        val road = road(25.0, "name" to "Mill Lane")
        assertEquals("Mill Lane 7", SpotLookup.describe(lat, lon, listOf(road, point(12.0, "addr:housenumber" to "7")), emptyList()).street)
        assertEquals("Church Street 2", SpotLookup.describe(lat, lon, listOf(road, point(12.0, "addr:housenumber" to "2", "addr:street" to "Church Street")), emptyList()).street)
        assertEquals("Mill Lane", SpotLookup.describe(lat, lon, listOf(road, point(90.0, "addr:housenumber" to "7")), emptyList()).street)
        assertNull(SpotLookup.describe(lat, lon, listOf(point(12.0, "addr:housenumber" to "7")), emptyList()).street)
    }

    @Test
    fun `village with the next town`() {
        val places = listOf(
            point(9_000.0, "place" to "town", "name" to "Tolmin"), point(1_200.0, "place" to "village", "name" to "Volče"),
            point(300.0, "place" to "locality", "name" to "Meadow"), point(60_000.0, "place" to "city", "name" to "Ljubljana"),
        )
        val info = SpotLookup.describe(lat, lon, emptyList(), places)
        assertEquals("Volče", info.place?.place?.name)
        assertEquals("Tolmin", info.town?.place?.name)
        // In the town itself nothing bigger is named
        val inTown = SpotLookup.describe(lat, lon, emptyList(), listOf(point(400.0, "place" to "town", "name" to "Tolmin"), places[3]))
        assertEquals("Tolmin", inTown.place?.place?.name); assertNull(inTown.town)
    }

    @Test
    fun `what stands there, nearest first`() {
        val info = SpotLookup.describe(
            lat, lon,
            listOf(
                point(40.0, "amenity" to "cafe", "name" to "Bar Soča"), point(10.0, "amenity" to "fuel", "brand" to "Petrol"),
                point(20.0, "tourism" to "viewpoint"), point(200.0, "amenity" to "restaurant", "name" to "Too Far"), point(5.0, "natural" to "tree"),
            ),
            emptyList(),
        )
        assertEquals(listOf("Petrol", "Viewpoint", "Bar Soča"), info.here.map { it.place.name })
        assertEquals("fuel", info.here[0].place.kind)
    }

    @Test
    fun `inside an area counts as right there`() {
        val d = 200 * m
        val camp = SpotElement(
            mapOf("tourism" to "camp_site", "name" to "Camp Koren"),
            doubleArrayOf(lat - d, lat + d, lat + d, lat - d, lat - d), doubleArrayOf(lon - d, lon - d, lon + d, lon + d, lon - d),
        )
        val info = SpotLookup.describe(lat, lon, listOf(camp), emptyList())
        assertEquals("Camp Koren", info.here.single().place.name)
        assertEquals(0.0, info.here.single().distanceM)
    }

    @Test
    fun `nothing known`() {
        assertTrue(SpotLookup.describe(lat, lon, listOf(SpotElement(mapOf("highway" to "track"), DoubleArray(0), DoubleArray(0))), emptyList()).isEmpty)
    }

    /** A square around the spot, [halfM] metres to each side. */
    private fun area(halfM: Double, vararg tags: Pair<String, String>): SpotElement {
        val h = halfM * m
        return SpotElement(mapOf(*tags), doubleArrayOf(lat - h, lat + h, lat + h, lat - h, lat - h), doubleArrayOf(lon - h, lon - h, lon + h, lon + h, lon - h))
    }

    @Test
    fun `a symbol is the point right there, not a neighbour`() {
        val near = listOf(point(12.0, "amenity" to "cafe", "name" to "Next Door"), point(0.0, "amenity" to "fuel", "brand" to "Shell"))
        val p = SpotLookup.placeAt(lat, lon, near)!!
        assertEquals("Shell" to "fuel", p.name to p.kind)
        assertEquals(lat to lon, p.lat to p.lon)
    }

    @Test
    fun `a symbol in the middle of an area is the smallest one around it, and a point comes first`() {
        val zoo = area(300.0, "tourism" to "zoo", "name" to "Zoo")
        val cafe = area(10.0, "amenity" to "cafe", "name" to "Bear Café")
        assertEquals("Bear Café", SpotLookup.placeAt(lat, lon, listOf(zoo, cafe))!!.name)
        assertEquals("Kiosk", SpotLookup.placeAt(lat, lon, listOf(zoo, cafe, point(0.0, "shop" to "kiosk", "name" to "Kiosk")))!!.name)
    }

    @Test
    fun `a peak has its name, a gate and a road nothing to tell`() {
        val peak = SpotLookup.placeAt(lat, lon, listOf(point(0.0, "natural" to "peak", "name" to "Triglav")))!!
        assertEquals("Triglav" to "peak", peak.name to peak.kind)
        assertNull(SpotLookup.placeAt(lat, lon, listOf(point(0.0, "barrier" to "gate"), road(0.0, "name" to "Mill Lane"))))
    }
}
