package app.northstar.brouter

import app.northstar.core.GeoPoint
import app.northstar.core.route.BRouterFormat
import app.northstar.core.route.BRouterProfiles
import app.northstar.core.route.Maneuver
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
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

    private fun route(from: GeoPoint, to: GeoPoint, profile: String, avoid: RouteAvoid = RouteAvoid.NONE, heading: Int? = null): Route =
        BRouterFormat.parse(engine.route(from, to, BRouterProfiles.apply(asset("northstar-$profile.brf").readText(), avoid), heading))

    private val Route.km: Double get() = points.zipWithNext { p, q -> hypot((q.lat - p.lat) * m, (q.lon - p.lon) * m * cos(10 * PI / 180)) }.sum() / 1000

    @Test
    fun `road takes the asphalt, offroad the gravel track`() {
        val road = route(a, c, "road")
        assertEquals(3.5, road.km, 0.1)
        assertEquals(2.5, route(a, c, "offroad").km, 0.1)
    }

    @Test
    fun `avoid motorways takes the long way round`() {
        assertEquals(3.0, route(c, d, "road").km, 0.1)
        assertEquals(7.0, route(c, d, "road", RouteAvoid(motorways = true)).km, 0.1)
        assertEquals(3.0, route(c, d, "road").km, 0.1, "the switch is not remembered from the route before")
    }

    @Test
    fun `turns come with the route`() {
        val r = route(a, d, "road")
        val turn = r.steps.first()
        assertTrue(turn.maneuver in setOf(Maneuver.RIGHT, Maneuver.SLIGHT_RIGHT, Maneuver.KEEP_RIGHT), "at C: ${r.steps.map { it.maneuver }}")
        val p = r.points[turn.pointIndex]
        assertEquals(0.0, hypot((p.lat - at(2000.0, 1500.0).lat) * m, (p.lon - at(2000.0, 1500.0).lon) * m), 60.0)
    }

    @Test
    fun `a heading is accepted`() { assertEquals(3.5, route(a, c, "road", heading = 90).km, 0.1) }

    @Test
    fun `a missing file is named`() {
        val e = assertFailsWith<BRouterEngine.Failed> { route(a, GeoPoint(10.1, -34.0), "road") }
        assertEquals("W35_N10", BRouterFormat.missingTile(e.message!!), e.message)
    }

    @Test
    fun `before the first download the missing file is named too`() {
        segments.deleteRecursively() // a new installation: no file was ever loaded, not even the folder is there
        val e = assertFailsWith<BRouterEngine.Failed> { route(a, c, "road") }
        assertEquals("W30_N10", BRouterFormat.missingTile(e.message!!), e.message)
    }

    @Test
    fun `out of time counts as too far`() {
        val profile = BRouterProfiles.apply(asset("northstar-road.brf").readText(), RouteAvoid.NONE)
        // The clock only runs in milliseconds, so a small network may be done in time once
        val e = (1..50).firstNotNullOfOrNull { runCatching { engine.route(a, c, profile, null, timeoutMs = 1) }.exceptionOrNull() }
        assertTrue(e is BRouterEngine.Failed && BRouterFormat.isTooFar(e.message!!), "$e")
    }

    @Test
    fun `cancel without a route is harmless`() { engine.cancel(); assertEquals(3.5, route(a, c, "road").km, 0.1) }

    @Test
    fun `far from any road is an error in words`() {
        val e = assertFailsWith<BRouterEngine.Failed> { route(a, GeoPoint(12.0, -28.0), "road") }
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
            try { route(a, c, "road") } catch (e: Exception) { /* fine: RoutingService turns it into a message */ }
        }
        assertTrue(unnoticed < 20, "$unnoticed damaged files passed the check")
    }
}
