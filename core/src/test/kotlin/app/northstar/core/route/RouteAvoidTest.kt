package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.json.Json
import app.northstar.core.json.arr
import app.northstar.core.json.obj
import app.northstar.core.json.str
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RouteAvoidTest {
    private val profileDir = File("../modules/brouter/src/main/assets/brouter")
    // Synthetic positions (no real rides)
    private val a = GeoPoint(51.0, 5.0)
    private val b = GeoPoint(51.1, 5.2)

    @Test
    fun `label names what is avoided`() {
        assertEquals("", RouteAvoid.NONE.label)
        assertEquals("no motorways", RouteAvoid(motorways = true).label)
        assertEquals("no motorways · no tolls", RouteAvoid(motorways = true, tolls = true).label)
    }

    @Test
    fun `both BRouter profiles carry the avoid switches and use them`() {
        for (kind in listOf(RouteProfile.ROAD, RouteProfile.OFFROAD)) {
            val name = BRouterProfiles.file(kind)
            val text = File(profileDir, name).readText()
            assertEquals(text, BRouterProfiles.apply(text, kind, RouteAvoid.NONE), name)
            val on = BRouterProfiles.apply(text, kind, RouteAvoid(motorways = true, tolls = true, badWays = true))
            assertTrue("assign avoid_bad_ways = true" in on, name)
            assertTrue("assign avoid_motorways = true" in on && "assign avoid_toll = true" in on, name)
            assertTrue(BRouterProfiles.MOTORWAYS_OFF !in on && BRouterProfiles.TOLLS_OFF !in on, name)
            // the switches are read in the way costs and at toll booths
            assertTrue("and avoid_motorways highway=motorway" in text && "and avoid_toll and toll=yes" in text, name)
            assertTrue("barrier=toll_booth" in text && "assign costfactor = add roughcost add basecost avoidcost" in text, name)
        }
    }

    @Test
    fun `only the chosen switch is set`() {
        val text = File(profileDir, "northstar-road.brf").readText()
        val tolls = BRouterProfiles.apply(text, RouteProfile.ROAD, RouteAvoid(tolls = true))
        assertTrue(BRouterProfiles.MOTORWAYS_OFF in tolls && "assign avoid_toll = true" in tolls)
    }

    @Test
    fun `curvy roads need the switch and the path model that knows the shape of a road`() {
        for (kind in RouteProfile.entries) {
            val text = File(profileDir, BRouterProfiles.file(kind)).readText()
            assertTrue(BRouterProfiles.CURVY_MODEL !in text && BRouterProfiles.CURVY_MODEL !in BRouterProfiles.apply(text, kind, RouteAvoid(motorways = true)))
            val curvy = BRouterProfiles.apply(text, kind, RouteAvoid(curvy = true))
            assertEquals(BRouterProfiles.CURVY_MODEL, curvy.lines().first())
            assertTrue("assign curvy = true" in curvy && BRouterProfiles.CURVY_OFF !in curvy)
        }
        assertEquals("no tolls · curvy", RouteAvoid(tolls = true, curvy = true).label)
        assertEquals("no tolls · curvy", RouteAvoid(tolls = true, curvy = true).labelToward("cafe"))
        assertEquals("no tolls · not curvy to fuel", RouteAvoid(tolls = true, curvy = true).labelToward("fuel"))
        assertEquals("not curvy to fuel", RouteAvoid(curvy = true).labelToward("fuel"))
        assertEquals("no tolls", RouteAvoid(tolls = true).labelToward("fuel"))
        assertTrue(RouteAvoid(curvy = true).any, "online: only the long request can ask for it")
        assertTrue(RouteAvoid(curvy = true, blocked = listOf(a)).choice == RouteAvoid(curvy = true))
    }

    @Test
    fun `GraphHopper body for curvy roads`() {
        val rules = Json.parse(GraphHopperRequest.routeBody(a, b, RouteProfile.ROAD, RouteAvoid(motorways = true, curvy = true))).obj("custom_model").arr("priority").orEmpty()
        assertEquals(listOf("road_class == MOTORWAY" to "0.01", "curvature >= 0.98" to "0.4"), rules.map { it.str("if") to it.str("multiply_by") })
    }

    @Test
    fun `a profile without switches is refused`() {
        assertFailsWith<IllegalArgumentException> { BRouterProfiles.apply("---context:global\n", RouteProfile.ROAD, RouteAvoid(motorways = true)) }
    }

    @Test
    fun `GraphHopper body has a custom model for what is avoided`() {
        val body = Json.parse(GraphHopperRequest.routeBody(a, b, RouteProfile.ROAD, RouteAvoid(motorways = true, tolls = true)))
        assertEquals("car", body.str("profile"))
        assertEquals(true, (body as Map<*, *>)["ch.disable"])
        assertEquals(false, body["points_encoded"])
        assertEquals(listOf(listOf(5.0, 51.0), listOf(5.2, 51.1)), body.arr("points"))
        val rules = body.obj("custom_model").arr("priority").orEmpty()
        assertEquals(listOf("road_class == MOTORWAY", "toll == ALL"), rules.map { it.str("if") })
        assertTrue(rules.all { it.str("multiply_by") == "0.01" })
    }

    @Test
    fun `GraphHopper body asks for a second route only when it is wanted`() {
        val one = Json.parse(GraphHopperRequest.routeBody(a, b, RouteProfile.ROAD, RouteAvoid(tolls = true))) as Map<*, *>
        val two = Json.parse(GraphHopperRequest.routeBody(a, b, RouteProfile.ROAD, RouteAvoid(tolls = true), others = true)) as Map<*, *>
        assertEquals(null, one["algorithm"])
        assertEquals("alternative_route", two["algorithm"]); assertEquals(2.0, two["alternative_route.max_paths"])
        assertEquals(one, two - "algorithm" - "alternative_route.max_paths")
    }

    @Test
    fun `GraphHopper body for tolls only on the offroad profile`() {
        val body = Json.parse(GraphHopperRequest.routeBody(a, b, RouteProfile.OFFROAD, RouteAvoid(tolls = true)))
        assertEquals("bike", body.str("profile"))
        assertEquals(listOf("toll == ALL"), body.obj("custom_model").arr("priority").orEmpty().map { it.str("if") })
    }

    @Test
    fun `GraphHopper body with bad ways and a blocked road`() {
        val blocked = List(70) { GeoPoint(51.0 + it * 0.0003, 5.0) }
        val model = Json.parse(GraphHopperRequest.routeBody(a, b, RouteProfile.OFFROAD_HARD, RouteAvoid(badWays = true, blocked = blocked))).obj("custom_model")
        val rules = model.arr("priority").orEmpty().map { it.str("if")!! }
        val areas = model.obj("areas").arr("features").orEmpty()
        assertTrue("smoothness == HORRIBLE" in rules.first())
        assertTrue(areas.size in 5..10, "${areas.size} areas")
        assertEquals(areas.map { "in_" + it.str("id") }, rules.drop(1))
        val ring = areas.first().obj("geometry").arr("coordinates")!!.first() as List<*>
        assertEquals(ring.first(), ring.last(), "a closed ring")
    }
}
