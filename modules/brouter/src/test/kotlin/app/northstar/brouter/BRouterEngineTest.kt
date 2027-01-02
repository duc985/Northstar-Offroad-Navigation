package app.northstar.brouter

import app.northstar.core.GeoPoint
import app.northstar.core.route.BRouterFormat
import app.northstar.core.route.BRouterProfiles
import app.northstar.core.route.Maneuver
import app.northstar.core.route.RoadBlock
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteChoice
import app.northstar.core.route.RouteProfile
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The real engine with Northstar's profiles on a made-up road network (tools/routing/make_fixture.py). */
class BRouterEngineTest {
    @TempDir lateinit var tmp: File
    private val segments get() = File(tmp, "segments")
    private val engine by lazy { BRouterEngine(segments, File(tmp, "work"), asset("lookups.dat").readBytes(), 32) }

    private fun asset(name: String) = File("src/main/assets/brouter/$name")

    @BeforeEach fun files() {
        segments.mkdirs()
        File(segments, "W30_N10.rd5").writeBytes(javaClass.getResourceAsStream("/routing/W30_N10.rd5")!!.readBytes())
    }

    private val m = 111_195.0
    private fun at(x: Double, y: Double) = GeoPoint(10 + y / m, -30 + x / (m * cos(10 * PI / 180)))
    private val a = at(20.0, 0.0); private val c = at(2000.0, 1490.0); private val d = at(4990.0, 1500.0)

    private fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, avoid: RouteAvoid = RouteAvoid.NONE, heading: Int? = null, alternative: Int = 0): Route =
        BRouterFormat.parse(engine.route(from, to, BRouterProfiles.apply(asset(BRouterProfiles.file(profile)).readText(), profile, avoid), heading, RoadBlock.nogos(avoid.blocked), alternative))

    private val Route.km: Double get() = points.zipWithNext { p, q -> hypot((q.lat - p.lat) * m, (q.lon - p.lon) * m * cos(10 * PI / 180)) }.sum() / 1000

    @Test
    fun `road takes the asphalt, offroad the gravel track`() {
        val road = route(a, c, RouteProfile.ROAD)
        assertEquals(3.5, road.km, 0.1)
        assertEquals(2.5, route(a, c, RouteProfile.OFFROAD).km, 0.1)
    }

    private val g = at(20_010.0, 0.0); private val h = at(23_990.0, 0.0)

    @Test
    fun `curvy roads are taken only when they are wanted`() {
        assertEquals(4.0, route(g, h, RouteProfile.ROAD).km, 0.1)
        for (p in RouteProfile.entries) {
            val curvy = route(g, h, p, RouteAvoid(curvy = true))
            assertEquals(5.36, curvy.km, 0.15, p.label)
            val normal = route(g, h, p)
            assertEquals(normal.durationS!! / normal.km, curvy.durationS!! / curvy.km, 1.0, "${p.label}: same speed, longer way")
            assertTrue(curvy.steps.none { it.maneuver in setOf(Maneuver.LEFT, Maneuver.RIGHT) && it.pointIndex in 5..curvy.points.size - 5 }, "bends are no turns")
        }
        assertEquals(4.0, route(g, h, RouteProfile.ROAD).km, 0.1, "the switch is not remembered from the route before")
    }

    @Test
    fun `curvy roads go together with everything else the rider chose`() {
        assertEquals(7.0, route(c, d, RouteProfile.ROAD, RouteAvoid(motorways = true, curvy = true)).km, 0.1)
        assertEquals(3.5, route(a, c, RouteProfile.ROAD, RouteAvoid(curvy = true), heading = 90).km, 0.1)
        val closed = RouteAvoid(curvy = true, blocked = listOf(at(22_000.0, 500.0 + 60 * kotlin.math.sin(2 * PI * 2000 / 300))))
        assertEquals(4.0, route(g, h, RouteProfile.ROAD, closed).km, 0.1, "the curvy road is closed")
    }

    @Test
    fun `the other route beside a curvy one`() {
        val avoid = RouteAvoid(curvy = true)
        val best = route(g, h, RouteProfile.ROAD, avoid)
        assertNotNull(RouteChoice.other(best.points, listOf(best, route(g, h, RouteProfile.ROAD, avoid, alternative = 1))))
    }

    @Test
    fun `avoid motorways takes the long way round`() {
        assertEquals(3.0, route(c, d, RouteProfile.ROAD).km, 0.1)
        assertEquals(7.0, route(c, d, RouteProfile.ROAD, RouteAvoid(motorways = true)).km, 0.1)
        assertEquals(3.0, route(c, d, RouteProfile.ROAD).km, 0.1, "the switch is not remembered from the route before")
    }

    @Test
    fun `every offroad level takes the firm gravel track`() {
        for (p in RouteProfile.entries.filter { it.offroad }) assertEquals(2.5, route(a, c, p).km, 0.1, p.label)
    }

    @Test
    fun `a destination in the closed stretch is said in words`() {
        val e = runCatching { route(a, c, RouteProfile.ROAD, RouteAvoid(blocked = listOf(c))) }.exceptionOrNull() as BRouterEngine.Failed
        assertEquals("The destination is in the closed stretch", BRouterFormat.errorText(e.message!!))
    }

    @Test
    fun `a blocked road is gone round, back the way the rider came`() {
        val before = route(a, c, RouteProfile.OFFROAD)
        val here = at(600.0, 450.0)
        val blocked = RoadBlock.ahead(before.toTrack("r"), before.toTrack("r").lengthMeters * 0.3, reversed = false, 500.0, here)
        assertTrue(RoadBlock.isOn(before.points, blocked))
        val round = route(here, c, RouteProfile.OFFROAD, RouteAvoid(blocked = blocked))
        assertFalse(RoadBlock.isOn(round.points, blocked))
        assertEquals(0.75 + 3.5, round.km, 0.15)
        assertEquals(1.75, route(here, c, RouteProfile.OFFROAD).km, 0.1, "the next route knows nothing of it")
    }

    @Test
    fun `the other route goes on other roads, and the best one from the second`() {
        // Between the gravel track and the road round it, where both are about as good
        val here = at(2000.0, 500.0)
        val best = route(here, a, RouteProfile.OFFROAD); val second = route(here, a, RouteProfile.OFFROAD, alternative = 1)
        assertEquals(3.5, best.km, 0.1); assertEquals(2.5, second.km, 0.1)
        assertEquals(second, RouteChoice.other(best.points, listOf(best, second)))
        assertEquals(best, RouteChoice.other(second.points, listOf(best, second)))
        assertEquals(3.5, route(here, a, RouteProfile.OFFROAD).km, 0.1, "the next route knows nothing of it")
    }

    @Test
    fun `where every other way is bad BRouter gives the same route again, and that is none`() {
        val best = route(a, c, RouteProfile.ROAD)
        assertNull(RouteChoice.other(best.points, listOf(best, route(a, c, RouteProfile.ROAD, alternative = 1))), "the gravel track on a road bike")
    }

    @Test
    fun `no other route round a closed road`() {
        val blocked = listOf(at(1000.0, 750.0))
        val second = route(a, c, RouteProfile.OFFROAD, RouteAvoid(blocked = blocked), alternative = 1)
        assertFalse(RoadBlock.isOn(second.points, blocked))
        assertNull(RouteChoice.other(route(a, c, RouteProfile.OFFROAD, RouteAvoid(blocked = blocked)).points, listOf(second)))
    }

    @Test
    fun `turns come with the route`() {
        val r = route(a, d, RouteProfile.ROAD)
        val turn = r.steps.first()
        assertTrue(turn.maneuver in setOf(Maneuver.RIGHT, Maneuver.SLIGHT_RIGHT, Maneuver.KEEP_RIGHT), "at C: ${r.steps.map { it.maneuver }}")
        val p = r.points[turn.pointIndex]
        assertEquals(0.0, hypot((p.lat - at(2000.0, 1500.0).lat) * m, (p.lon - at(2000.0, 1500.0).lon) * m), 60.0)
    }

    @Test
    fun `a heading is accepted`() { assertEquals(3.5, route(a, c, RouteProfile.ROAD, heading = 90).km, 0.1) }

    @Test
    fun `a missing file is named`() {
        val e = assertFailsWith<BRouterEngine.Failed> { route(a, GeoPoint(10.1, -34.0), RouteProfile.ROAD) }
        assertEquals("W35_N10", BRouterFormat.missingTile(e.message!!), e.message)
    }

    @Test
    fun `before the first download the missing file is named too`() {
        segments.deleteRecursively() // a new installation: no file was ever loaded, not even the folder is there
        val e = assertFailsWith<BRouterEngine.Failed> { route(a, c, RouteProfile.ROAD) }
        assertEquals("W30_N10", BRouterFormat.missingTile(e.message!!), e.message)
    }

    @Test
    fun `out of time counts as too far`() {
        val profile = BRouterProfiles.apply(asset("northstar-road.brf").readText(), RouteProfile.ROAD, RouteAvoid.NONE)
        // The clock only runs in milliseconds, so a small network is often done in time once the JVM is warm
        val e = (1..5000).firstNotNullOfOrNull { runCatching { engine.route(a, c, profile, null, timeoutMs = 1) }.exceptionOrNull() }
        assertTrue(e is BRouterEngine.Failed && BRouterFormat.isTooFar(e.message!!), "$e")
    }

    @Test
    fun `cancel without a route is harmless`() { engine.cancel(); assertEquals(3.5, route(a, c, RouteProfile.ROAD).km, 0.1) }

    @Test
    fun `far from any road is an error in words`() {
        val e = assertFailsWith<BRouterEngine.Failed> { route(a, GeoPoint(12.0, -28.0), RouteProfile.ROAD) }
        assertTrue("destination" in BRouterFormat.errorText(e.message!!), e.message)
    }

    @Test
    fun `check finds damage, and damaged files never do more than fail`() {
        val file = File(segments, "W30_N10.rd5"); val good = file.readBytes()
        assertNull(engine.check(file))
        file.writeBytes(good.copyOf(good.size / 2)); assertNotNull(engine.check(file))
        file.writeBytes(ByteArray(0)); assertNotNull(engine.check(file))
        file.writeText("<html>not found</html>".repeat(50)); assertNotNull(engine.check(file))
        val random = Random(1)
        var unnoticed = 0
        repeat(200) {
            val bad = good.copyOf().also { b -> b[random.nextInt(b.size)] = random.nextInt(256).toByte() }
            if (bad.contentEquals(good)) return@repeat
            file.writeBytes(bad)
            if (engine.check(file) == null) unnoticed++
            try { route(a, c, RouteProfile.ROAD) } catch (e: Exception) { /* fine: RoutingService turns it into a message */ }
        }
        assertTrue(unnoticed < 20, "$unnoticed damaged files passed the check")
    }
}
