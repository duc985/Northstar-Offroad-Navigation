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
        for (name in listOf("northstar-road.brf", "northstar-offroad.brf")) {
            val text = File(profileDir, name).readText()
            assertEquals(text, BRouterProfiles.apply(text, RouteAvoid.NONE), name)
            val on = BRouterProfiles.apply(text, RouteAvoid(motorways = true, tolls = true))
            assertTrue("assign avoid_motorways = true" in on && "assign avoid_toll = true" in on, name)
            assertTrue(BRouterProfiles.MOTORWAYS_OFF !in on && BRouterProfiles.TOLLS_OFF !in on, name)
            // the switches are read in the way costs and at toll booths
            assertTrue("and avoid_motorways highway=motorway" in text && "and avoid_toll and toll=yes" in text, name)
            assertTrue("barrier=toll_booth" in text && "assign costfactor = add basecost avoidcost" in text, name)
        }
    }

    @Test
    fun `only the chosen switch is set`() {
        val text = File(profileDir, "northstar-road.brf").readText()
        val tolls = BRouterProfiles.apply(text, RouteAvoid(tolls = true))
        assertTrue(BRouterProfiles.MOTORWAYS_OFF in tolls && "assign avoid_toll = true" in tolls)
    }

    @Test
    fun `a profile without switches is refused`() {
        assertFailsWith<IllegalArgumentException> { BRouterProfiles.apply("---context:global\n", RouteAvoid(motorways = true)) }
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
    fun `GraphHopper body for tolls only on the offroad profile`() {
        val body = Json.parse(GraphHopperRequest.routeBody(a, b, RouteProfile.OFFROAD, RouteAvoid(tolls = true)))
        assertEquals("bike", body.str("profile"))
        assertEquals(listOf("toll == ALL"), body.obj("custom_model").arr("priority").orEmpty().map { it.str("if") })
    }
}
