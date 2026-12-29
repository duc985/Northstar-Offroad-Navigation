package app.northstar.core.route

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** What Northstar's BRouter profiles really charge for a road. From [FORBIDDEN] on BRouter doesn't use a way at all. */
class RoutePenaltyTest {
    private fun text(name: String) = File("../modules/brouter/src/main/assets/brouter/northstar-$name.brf").readText()
    private fun profile(name: String, avoid: RouteAvoid = RouteAvoid.NONE) = BrfProfile(BRouterProfiles.apply(text(name), avoid))
    private val road = profile("road")
    private val offroad = profile("offroad")
    private val noMotorways = RouteAvoid(motorways = true)
    private val noTolls = RouteAvoid(tolls = true)

    @Test
    fun `road - avoided motorways cost far more, but stay possible`() {
        val avoiding = profile("road", noMotorways)
        for (m in listOf("highway=motorway", "highway=motorway_link")) {
            assertEquals(1.6, road.wayCost(m), 1e-9)
            assertTrue(avoiding.wayCost(m) > 7 * road.wayCost(m) && avoiding.wayCost(m) < FORBIDDEN, m)
        }
        for (other in listOf("highway=trunk", "highway=secondary", "highway=unclassified")) assertEquals(road.wayCost(other), avoiding.wayCost(other), other)
    }

    @Test
    fun `toll roads and toll booths, unless motorcycles are free`() {
        for (name in listOf("road", "offroad")) {
            val normal = profile(name); val avoiding = profile(name, noTolls)
            val toll = arrayOf("highway=primary", "toll=yes")
            assertEquals(normal.wayCost("highway=primary"), normal.wayCost(*toll), "$name: toll costs nothing extra when it isn't avoided")
            assertEquals(normal.wayCost(*toll) + 10, avoiding.wayCost(*toll), 1e-9)
            assertTrue(avoiding.wayCost(*toll) < FORBIDDEN)
            assertEquals(normal.wayCost(*toll), avoiding.wayCost(*toll, "toll:motorcycle=no"), 1e-9)
            assertEquals(0.0, normal.nodeCost("barrier=toll_booth"))
            assertEquals(5000.0, avoiding.nodeCost("barrier=toll_booth"))
        }
    }

    @Test
    fun `both together add up`() {
        val both = profile("road", RouteAvoid(motorways = true, tolls = true))
        assertEquals(road.wayCost("highway=motorway") + 20, both.wayCost("highway=motorway", "toll=yes"), 1e-9)
    }

    @Test
    fun `offroad prefers tracks and small unpaved roads`() {
        val order = listOf(
            arrayOf("highway=track", "tracktype=grade2"), arrayOf("highway=track", "tracktype=grade4"),
            arrayOf("highway=secondary"), arrayOf("highway=primary"), arrayOf("highway=trunk"), arrayOf("highway=motorway"),
        ).map { offroad.wayCost(*it) }
        assertEquals(order.sorted(), order)
        assertTrue(offroad.wayCost("highway=unclassified", "surface=gravel") < offroad.wayCost("highway=unclassified", "surface=asphalt"))
        assertTrue(offroad.wayCost("highway=motorway") >= FORBIDDEN)
    }

    @Test
    fun `road keeps off unpaved roads and tracks`() {
        assertEquals(4.0, road.wayCost("highway=tertiary", "surface=gravel") - road.wayCost("highway=tertiary", "surface=asphalt"), 1e-9)
        assertTrue(road.wayCost("highway=track") >= FORBIDDEN)
    }

    @Test
    fun `no way where motorcycles may not go`() {
        for (p in listOf(road, offroad)) {
            assertTrue(p.wayCost("highway=unclassified", "access=no") >= FORBIDDEN)
            assertTrue(p.wayCost("highway=unclassified", "motor_vehicle=private") >= FORBIDDEN)
            assertTrue(p.wayCost("highway=unclassified", "motorcycle=no", "motor_vehicle=yes") >= FORBIDDEN, "the more exact tag wins")
            assertTrue(p.wayCost("highway=unclassified", "motorcycle=yes", "motor_vehicle=no") < FORBIDDEN, "the more exact tag wins")
            assertTrue(p.wayCost("highway=secondary", "oneway=-1") >= FORBIDDEN, "one-way street")
            assertTrue(p.nodeCost("barrier=bollard") > 0)
        }
        assertTrue(offroad.wayCost("highway=path") >= FORBIDDEN)
        assertTrue(offroad.wayCost("highway=path", "motorcycle=yes") < FORBIDDEN)
        assertEquals(0.0, offroad.nodeCost("barrier=gate"), "a gate can be opened offroad")
    }

    @Test
    fun `the calculator refuses what it doesn't know`() {
        assertFailsWith<IllegalArgumentException> { BrfProfile("---context:global\n---context:way\nassign costfactor = maximum 1 2\n").wayCost("highway=track") }
    }

    private companion object {
        const val FORBIDDEN = 10_000.0
    }
}
