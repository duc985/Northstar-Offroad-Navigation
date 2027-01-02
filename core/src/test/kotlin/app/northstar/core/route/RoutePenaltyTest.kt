package app.northstar.core.route

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** What Northstar's BRouter profiles really charge for a road. From [FORBIDDEN] on BRouter doesn't use a way at all. */
class RoutePenaltyTest {
    private fun profile(name: String, avoid: RouteAvoid = RouteAvoid.NONE) = profile(if (name == "road") RouteProfile.ROAD else RouteProfile.OFFROAD, avoid)
    private fun profile(kind: RouteProfile, avoid: RouteAvoid = RouteAvoid.NONE) = BrfProfile(BRouterProfiles.apply(File("../modules/brouter/src/main/assets/brouter/${BRouterProfiles.file(kind)}").readText(), kind, avoid))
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
    fun `light keeps to firm tracks, hard looks for the soft ones`() {
        val light = profile(RouteProfile.OFFROAD_LIGHT); val hard = profile(RouteProfile.OFFROAD_HARD)
        fun BrfProfile.grade(n: Int) = wayCost("highway=track", "tracktype=grade$n")
        for (n in 4..5) {
            assertTrue(light.grade(n) > 5 * light.grade(2), "light, grade$n")
            assertTrue(light.grade(n) > light.wayCost("highway=secondary"), "light rather takes the road than grade$n")
            assertTrue(hard.grade(n) <= hard.grade(3) && hard.grade(n) < offroad.grade(n), "hard, grade$n")
        }
        assertTrue(hard.wayCost("highway=unclassified", "surface=asphalt") > offroad.wayCost("highway=unclassified", "surface=asphalt"))
        assertTrue(listOf(light, offroad, hard).all { p -> (1..5).all { p.grade(it) in 1.0..FORBIDDEN } }, "below 1 BRouter's estimate is wrong")
    }

    @Test
    fun `bad ways cost more the rougher they are, and stay possible`() {
        val rough = listOf("very_bad", "horrible", "very_horrible", "impassable")
        for (kind in RouteProfile.entries) {
            val normal = profile(kind); val avoiding = profile(kind, RouteAvoid(badWays = true))
            val way = if (kind.offroad) "highway=track" else "highway=tertiary"
            val costs = rough.map { avoiding.wayCost(way, "smoothness=$it") }
            assertEquals(costs.sorted(), costs, kind.name)
            assertTrue(costs.first() >= avoiding.wayCost(way) + 4 && costs.last() < FORBIDDEN, kind.name)
            assertEquals(normal.wayCost(way) + 20, normal.wayCost(way, "smoothness=impassable"), 1e-9, "impassable is always avoided")
            assertEquals(normal.wayCost(way), avoiding.wayCost(way), 1e-9, "nothing known: nothing changes")
        }
        assertEquals(offroad.wayCost("highway=track"), offroad.wayCost("highway=track", "smoothness=horrible"), 1e-9, "medium as before without the switch")
    }

    @Test
    fun `road keeps off unpaved roads and tracks`() {
        assertEquals(4.0, road.wayCost("highway=tertiary", "surface=gravel") - road.wayCost("highway=tertiary", "surface=asphalt"), 1e-9)
        assertTrue(road.wayCost("highway=track") >= FORBIDDEN)
    }

    @Test
    fun `curvy roads - a straight costs more, bends count outside towns only, tags cost what they did`() {
        for (kind in RouteProfile.entries) {
            val normal = profile(kind); val curvy = profile(kind, RouteAvoid(curvy = true))
            fun way(vararg t: String) = curvy.values("way", t.associate { it.substringBefore('=') to it.substringAfter('=') })
            for (w in listOf("highway=motorway", "highway=secondary", "highway=residential")) assertEquals(normal.wayCost(w), curvy.wayCost(w), 1e-9, "$kind $w")
            assertEquals(if (kind.offroad) 1.0 else 2.0, way("highway=secondary")["straightcost"])
            assertEquals(0.0, normal.values("way", mapOf("highway" to "secondary"))["straightcost"])
            for (w in listOf("highway=primary", "highway=unclassified")) assertEquals(1.0, way(w)["curvescount"], "$kind $w")
            assertEquals(if (kind.offroad) 1.0 else 0.0, way("highway=track")["curvescount"])
            for (w in listOf("highway=residential", "highway=service", "highway=primary_link")) assertEquals(0.0, way(w)["curvescount"], "$kind $w")
            assertEquals(0.0, way("highway=secondary", "junction=roundabout")["curvescount"])
            assertTrue(way("highway=secondary").getValue("turncost") > normal.values("way", mapOf("highway" to "secondary")).getValue("turncost"))
        }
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
