package app.northstar.routing

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.GpsFix
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.core.search.NamedPlace
import app.northstar.gpx.GpxRepository
import app.northstar.location.Navigation
import app.northstar.module.RouteProvider
import app.northstar.search.Destination
import app.northstar.testing.FakeContext
import app.northstar.testing.MainThread
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** How often [RouteNavigator] computes the route again for a rider who keeps riding another way, with what the screen does played here. */
class ReroutePauseTest {
    /** Always straight to the destination. */
    private inner class Router(override val online: Boolean) : RouteProvider {
        override val label = if (online) "Online" else "Offline"
        @Volatile var fails = false
        /** When it was asked, in seconds. */
        val asked = CopyOnWriteArrayList<Int>()
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            asked += second
            if (fails) throw RoutingException("No route found")
            return Route(listOf(from, to).map { TrackPoint(it.lat, it.lon) }, emptyList())
        }
    }

    private val deviceClock = RouteNavigator.clock
    private val begin = GeoPoint(30.0, -30.0)
    private val goal = destination(begin, 0.0, 50_000.0).let { NamedPlace("Hotel", "Hotel", it.lat, it.lon) }
    private var here = begin

    private fun main(block: () -> Unit) = runBlocking { withContext(Dispatchers.Main) { block() } }
    private fun fix() = main {
        Navigation.onFix(GpsFix(here.lat, here.lon, 20.0, null, 4.0, 1_800_000_000_000L + second * 1000L, altitudeM = null, receivedAtMs = second * 1000L))
    }.also { main { } }

    /** Waits for the router, then the screen follows the new route. */
    private fun settle() {
        runBlocking { assertTrue(withTimeoutOrNull(5_000) { while (withContext(Dispatchers.Main) { RouteNavigator.busy.value != null }) delay(2) } != null, "still busy") }
        main {
            val r = RouteNavigator.followRequest.value ?: return@main
            if (!RouteNavigator.takeRequest(r)) return@main
            repo.activeKey = r.key; repo.activeReversed = r.reversed
            Navigation.setTrack(RouteNavigator.active.value?.route?.let { Track("Route", it.points) }.takeIf { r.key == RouteNavigator.KEY }, r.reversed, emptyList(), r.alongM)
        }
    }

    /** Rides at 20 m/s for [seconds]. */
    private fun ride(bearingDeg: Double, seconds: Int) = repeat(seconds) {
        second++
        here = destination(here, bearingDeg, 20.0)
        fix(); settle()
    }

    private fun start(router: Router) {
        RouteNavigator.providers = { listOf(router) }
        fix()
        main { Destination.set(goal); RouteNavigator.start(router, goal) }
        settle()
    }

    private fun assertPauses(expected: List<Int>, router: Router) {
        val pauses = router.asked.zipWithNext { a, b -> b - a }
        assertTrue(pauses.size >= expected.size && pauses.zip(expected).all { (a, b) -> a in b..b + 2 }, "$pauses, not $expected")
    }

    @BeforeEach
    fun reset() {
        main {
            RouteNavigator.clock = { second * 1000L }
            Destination.set(null); RouteNavigator.stop(); TrackDetour.forget(); repo.activeKey = null
            Navigation.setTrack(null, false, emptyList())
            RouteNavigator.setProfile(RouteProfile.ROAD); RouteNavigator.setAvoid(RouteAvoid.NONE)
        }
        settle()
    }

    @AfterEach
    fun after() = main { RouteNavigator.stop(); RouteNavigator.clock = deviceClock }

    @Test
    fun `whoever keeps riding another way is routed again less and less often`() {
        val router = Router(online = false)
        start(router); ride(90.0, 290)
        assertPauses(listOf(20, 20, 40, 80, 120), router)
    }

    @Test
    fun `online the pauses are longer from the start`() {
        val router = Router(online = true)
        start(router); ride(90.0, 250)
        assertPauses(listOf(60, 60, 120), router)
    }

    @Test
    fun `back on the route for a while, the next one comes soon again`() {
        val router = Router(online = false)
        start(router); ride(90.0, 165) // the next pause would be two minutes
        val before = router.asked.size
        ride(0.0, 60) // the last route lies some way back: a new one comes first, or the rider gets on it
        while (router.asked.size == before) ride(0.0, 10)
        ride(0.0, 40)
        val settled = router.asked.size; val turnedOff = second
        ride(90.0, 20)
        assertEquals(settled + 1, router.asked.size, "asked at ${router.asked}, turned off at $turnedOff")
    }

    @Test
    fun `a router that finds nothing is asked less often too`() {
        val router = Router(online = false)
        start(router); router.fails = true; ride(90.0, 170)
        assertPauses(listOf(20, 20, 40, 80), router)
    }

    private companion object {
        @TempDir @JvmStatic lateinit var dir: File
        lateinit var repo: GpxRepository
        /** Goes on from test to test, as the clock of a device does. */
        @Volatile private var second = 0

        @BeforeAll @JvmStatic
        fun start() {
            MainThread.install()
            val context = FakeContext(dir)
            repo = GpxRepository(context)
            runBlocking { withContext(Dispatchers.Main) { Destination.init(context); RouteNavigator.init(context) } }
        }
    }
}
