package app.northstar.routing

import android.content.Context
import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.poseAt
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.core.search.NamedPlace
import app.northstar.gpx.GpxRepository
import app.northstar.location.LocationHub
import app.northstar.location.Navigation
import app.northstar.module.RouteProvider
import app.northstar.search.Destination
import app.northstar.testing.FakeContext
import app.northstar.testing.MainThread
import app.northstar.testing.straightTrack
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** "Other route" through [RouteNavigator], with what the screen does played here. */
class OtherRouteTest {
    /** Straight on, and 1 km to the side; from there on the side as long as it is the second one. */
    private class Router : RouteProvider {
        override val label = "Offline"
        override val online = false
        @Volatile var asked: RouteAvoid? = null
        @Volatile var onlyOne = false
        @Volatile var fails = false
        /** The second one has a way round a closed road. */
        @Volatile var wayRound = false
        @Volatile var all = 0
        @Volatile var gate: CountDownLatch? = null
        override fun cancel() { gate?.countDown() }
        private fun line(vararg p: GeoPoint) = Route(p.map { TrackPoint(it.lat, it.lon) }, emptyList())
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            asked = avoid
            gate?.await()
            if (fails) throw RoutingException("No route found")
            return line(from, to)
        }
        override fun routes(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Sequence<Route> = sequence {
            yield(route(from, to, profile, headingDeg, avoid))
            all++
            val side = destination(to, 90.0, 1_000.0)
            val round = destination(from, 90.0, 500.0)
            if (wayRound) yield(line(from, round, destination(round, 0.0, 1_500.0), destination(from, 0.0, 1_500.0), side, to))
            else if (!onlyOne) yield(line(from, GeoPoint(from.lat, side.lon), side, to))
        }
    }

    private val router = Router()
    private val track = straightTrack(n = 201, name = "Tour")
    private val goal = at(15_000.0).let { NamedPlace("Hotel", "Hotel", it.lat, it.lon) }
    private var clock = 0L

    private fun at(m: Double) = track.poseAt(m).let { GeoPoint(it.lat, it.lon) }
    private fun main(block: () -> Unit) = runBlocking { withContext(Dispatchers.Main) { block() } }
    private fun fix(p: GeoPoint, speedMps: Double = 0.0) = main {
        clock += 1000
        Navigation.onFix(GpsFix(p.lat, p.lon, speedMps, null, 4.0, 1_800_000_000_000L + clock, altitudeM = null, receivedAtMs = clock))
    }.also { main { } }

    private fun waitFor(what: String, condition: () -> Boolean) = runBlocking {
        assertTrue(withTimeoutOrNull(5_000) { while (!withContext(Dispatchers.Main) { condition() }) delay(5) } != null, what)
    }

    private fun screen() = main {
        val r = RouteNavigator.followRequest.value ?: return@main
        if (!RouteNavigator.takeRequest(r)) return@main
        repo.activeKey = r.key; repo.activeReversed = r.reversed
        val route = RouteNavigator.active.value?.route?.let { Track("Route", it.points) }
        Navigation.setTrack(route.takeIf { r.key == RouteNavigator.KEY }, r.reversed, emptyList(), r.alongM)
    }

    @BeforeEach
    fun reset() {
        main {
            OtherRoute.drop(); RoadBlocked.drop(); Destination.set(null); RouteNavigator.stop(); TrackDetour.forget(); repo.activeKey = null
            Navigation.setTrack(null, false, emptyList())
            RouteNavigator.setProfile(RouteProfile.ROAD); RouteNavigator.setAvoid(RouteAvoid.NONE)
            RouteNavigator.providers = { listOf(router) }
        }
        screen()
    }

    private fun onRoute() {
        fix(at(5_000.0))
        main { Destination.set(goal); RouteNavigator.start(router, goal) }
        waitFor("no route") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        screen(); fix(at(5_000.0)); fix(at(5_000.0))
    }

    private fun search() {
        main { OtherRoute.search() }
        waitFor("no answer") { OtherRoute.state.value.let { it != null && it !is OtherRoute.State.Searching } }
    }

    private fun take(): RouteNavigator.Active {
        val before = RouteNavigator.active.value
        search()
        main { assertTrue(OtherRoute.take()) }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        screen(); fix(at(5_000.0))
        return RouteNavigator.active.value!!
    }

    private fun side(m: Double) = destination(at(m), 90.0, 1_000.0)
    private val RouteNavigator.Active.isSide get() = route.points.size >= 4
    private fun reason() = (OtherRoute.state.value as OtherRoute.State.None).reason

    @Test
    fun `both are shown, and only taking it changes the navigation`() {
        onRoute()
        val before = RouteNavigator.active.value!!
        search()
        val found = OtherRoute.state.value as OtherRoute.State.Found
        assertEquals(10_000.0, found.current.lengthMeters, 30.0); assertEquals(12_000.0, found.other.lengthMeters, 30.0)
        assertSame(before, RouteNavigator.active.value); assertNull(RouteNavigator.busy.value)
        main { assertTrue(OtherRoute.take()) }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        screen()
        val now = RouteNavigator.active.value!!
        assertTrue(now.chosen && now.isSide); assertEquals(goal, now.destination); assertEquals(goal, Destination.place.value)
        assertEquals(RouteNavigator.KEY, repo.activeKey); assertNull(OtherRoute.state.value)
    }

    @Test
    fun `on the second route the best one is the other, and taking it is like a new start`() {
        onRoute(); take()
        val now = take()
        assertFalse(now.isSide); assertFalse(now.chosen)
    }

    @Test
    fun `off the chosen route it goes on along it`() {
        onRoute()
        val chosen = take()
        fix(side(7_000.0)); fix(side(7_000.0))
        main { RouteNavigator.recalculate(chosen, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== chosen && RouteNavigator.busy.value == null }
        assertTrue(RouteNavigator.active.value!!.isSide && RouteNavigator.active.value!!.chosen)
    }

    @Test
    fun `a route nobody chose is computed again without asking for others`() {
        onRoute()
        val before = RouteNavigator.active.value!!
        main { RouteNavigator.recalculate(before, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== before && RouteNavigator.busy.value == null }
        assertEquals(0, router.all); assertFalse(RouteNavigator.active.value!!.isSide)
    }

    @Test
    fun `a detour on the chosen route goes on along it`() {
        onRoute(); take()
        fix(side(5_000.0)); fix(side(7_000.0)); fix(side(7_000.0))
        router.wayRound = true
        main { RoadBlocked.search(router, RouteNavigator.KEY, "", 500.0) }
        waitFor("no detour") { RoadBlocked.state.value is RoadBlocked.State.Found }
        val before = RouteNavigator.active.value
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        assertTrue(RouteNavigator.active.value!!.isSide && RouteNavigator.active.value!!.chosen && RouteNavigator.active.value!!.avoid.blocked.isNotEmpty())
    }

    @Test
    fun `after a restart it is still the chosen one`() {
        onRoute(); take()
        main { RouteNavigator.restore(context) }
        fix(at(5_000.0))
        waitFor("not continued") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        assertTrue(RouteNavigator.active.value!!.isSide && RouteNavigator.active.value!!.chosen)
    }

    @Test
    fun `after a restart without the old line the best route leads on`() {
        onRoute(); take()
        main { RouteNavigator.restore(context) }
        File(context.filesDir, "gpx/${RouteNavigator.FILE_NAME}").writeText("<gpx")
        fix(at(5_000.0))
        waitFor("not continued") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        assertFalse(RouteNavigator.active.value!!.isSide)
    }

    @Test
    fun `a new destination forgets the choice`() {
        onRoute(); take(); onRoute()
        assertFalse(RouteNavigator.active.value!!.chosen)
        assertFalse(context.getSharedPreferences("routing", Context.MODE_PRIVATE).getBoolean("chosen", true))
    }

    @Test
    fun `ridden past the turn, it is looked for again from there`() {
        onRoute(); search()
        val before = RouteNavigator.active.value
        fix(at(6_000.0)); fix(at(6_000.0))
        main { assertFalse(OtherRoute.take()) }
        waitFor("no answer") { OtherRoute.state.value is OtherRoute.State.Found }
        assertEquals(9_000.0, (OtherRoute.state.value as OtherRoute.State.Found).current.lengthMeters, 30.0)
        assertSame(before, RouteNavigator.active.value)
    }

    @Test
    fun `none there, the router fails, or no route yet - said in words, nothing changes`() {
        onRoute()
        val before = RouteNavigator.active.value
        router.onlyOne = true; search()
        assertEquals("No second route here that is really different.", reason())
        router.fails = true; search()
        assertEquals("No route found", reason())
        assertSame(before, RouteNavigator.active.value); assertNull(RouteNavigator.busy.value)
        main { RouteNavigator.restore(context) }; search()
        assertEquals("The route is not ready yet. Try again in a moment.", reason())
    }

    @Test
    fun `a second route through the closed road is none`() {
        onRoute()
        main { RoadBlocked.search(router, RouteNavigator.KEY, "", 500.0) }
        waitFor("no answer") { RoadBlocked.state.value is RoadBlocked.State.None }
        val a = RouteNavigator.active.value!!
        val closed = listOf(side(8_000.0))
        main { RouteNavigator.accept(RouteNavigator.Active(a.destination, a.provider, a.profile, a.route, RouteAvoid(blocked = closed))) }
        waitFor("not taken") { RouteNavigator.active.value !== a }
        screen(); fix(at(5_000.0)); search()
        assertEquals(closed, router.asked!!.blocked)
        assertEquals("No second route here that is really different.", reason())
    }

    @Test
    fun `closing the window ends the search`() {
        onRoute()
        val before = RouteNavigator.active.value
        router.gate = CountDownLatch(1)
        main { OtherRoute.search() }
        assertTrue(OtherRoute.state.value is OtherRoute.State.Searching)
        main { OtherRoute.drop() }
        waitFor("still busy") { RouteNavigator.busy.value == null }
        runBlocking { delay(100) }
        assertEquals(0, router.all, "the second one is not begun any more: it would end the next request")
        assertNull(OtherRoute.state.value); assertSame(before, RouteNavigator.active.value)
    }

    private companion object {
        @TempDir @JvmStatic lateinit var dir: File
        lateinit var repo: GpxRepository
        lateinit var context: FakeContext

        @BeforeAll @JvmStatic
        fun start() {
            MainThread.install()
            context = FakeContext(dir)
            repo = GpxRepository(context)
            runBlocking { withContext(Dispatchers.Main) { Destination.init(context); RouteNavigator.init(context) } }
        }
    }
}
