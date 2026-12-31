package app.northstar.routing

import android.content.Context
import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.poseAt
import app.northstar.core.route.RoadBlock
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

/** "Road blocked" on a route and on a track, through [RouteNavigator], with what the screen does played here. */
class RoadBlockedTest {
    /** Straight on, or 1 km to the side round what is blocked. */
    private class Router : RouteProvider {
        override val label = "Offline"
        override val online = false
        @Volatile var asked: RouteAvoid? = null
        @Volatile var profile: RouteProfile? = null
        @Volatile var noWayRound = false
        @Volatile var fails = false
        @Volatile var gate: CountDownLatch? = null
        override fun cancel() { gate?.countDown() }
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            asked = avoid; this.profile = profile
            gate?.await()
            if (fails) throw RoutingException("No route found")
            val via = if (avoid.blocked.isEmpty() || noWayRound) emptyList() else listOf(destination(from, 90.0, 1_000.0), destination(to, 90.0, 1_000.0))
            return Route((listOf(from) + via + to).map { TrackPoint(it.lat, it.lon) }, emptyList())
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
        Navigation.setTrack(if (r.key == RouteNavigator.KEY) route else if (r.key == null) null else track, r.reversed, emptyList(), r.alongM)
    }

    @BeforeEach
    fun reset() {
        main {
            RoadBlocked.drop(); Destination.set(null); RouteNavigator.stop(); TrackDetour.forget(); repo.activeKey = null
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

    private fun search(stretchM: Double = 500.0) {
        main { RoadBlocked.search(router, repo.activeKey!!, "Tour", stretchM) }
        waitFor("no answer") { RoadBlocked.state.value.let { it != null && it != RoadBlocked.State.Searching } }
    }

    @Test
    fun `on a route the detour is shown first, then taken, and stays blocked when it is computed again`() {
        onRoute()
        val before = RouteNavigator.active.value!!
        search()
        val found = RoadBlocked.state.value as RoadBlocked.State.Found
        assertEquals(12_000.0, found.totalM, 30.0); assertEquals(2_000.0, found.extraM, 30.0)
        assertSame(before, RouteNavigator.active.value, "nothing changes before the rider takes it")
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        screen()
        val now = RouteNavigator.active.value!!
        assertEquals(goal, now.destination)
        assertTrue(now.avoid.blocked.isNotEmpty())
        assertEquals(RouteAvoid.NONE, RouteNavigator.avoid.value, "not a lasting choice")
        assertEquals(now.avoid.blocked.size, RoadBlock.read(context.getSharedPreferences("routing", Context.MODE_PRIVATE).getString("blocked", null)).size, "known after a restart")
        main { RouteNavigator.recalculate(now, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== now && RouteNavigator.busy.value == null }
        assertEquals(now.avoid.blocked, router.asked!!.blocked)
        // Another navigation starts without it
        onRoute()
        assertEquals(emptyList<GeoPoint>(), router.asked!!.blocked)
    }

    @Test
    fun `on a track the way round leads behind the closed stretch and the track goes on there`() {
        for (reversed in listOf(false, true)) {
            reset()
            main { repo.activeKey = KEY; repo.activeReversed = reversed; Navigation.setTrack(track, reversed, emptyList()) }
            fix(at(5_000.0)); fix(at(5_000.0))
            search(100.0)
            main { RoadBlocked.take() }
            waitFor("not taken") { RouteNavigator.active.value != null }
            screen()
            val then = RouteNavigator.active.value!!.then!!
            assertEquals(KEY, then.key); assertEquals(reversed, then.reversed)
            assertEquals(if (reversed) 4_790.0 else 5_210.0, then.alongM!!, 5.0)
            fix(at(then.alongM)); fix(at(then.alongM))
            waitFor("track not reached") { RouteNavigator.active.value == null }
            screen()
            assertEquals(KEY, repo.activeKey); assertEquals(reversed, repo.activeReversed)
        }
    }

    /** Where the track is followed again when the rider goes [from] .. [to] metres along it; null = not at all. */
    private fun ride(from: Int, to: Int, there: (Double) -> GeoPoint = ::at): Int? =
        (if (to >= from) from..to step 20 else from downTo to step 20).firstOrNull { m ->
            fix(there(m.toDouble()), 10.0); fix(there(m.toDouble()), 10.0)
            RouteNavigator.active.value == null
        }.also { screen() }

    private fun detour(reversed: Boolean = false, stretchM: Double = 500.0) {
        main { repo.activeKey = KEY; repo.activeReversed = reversed; Navigation.setTrack(track, reversed, emptyList()) }
        fix(at(5_000.0)); fix(at(5_000.0))
        search(stretchM)
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value != null }
        screen(); fix(at(5_000.0))
    }

    @Test
    fun `riding the way round to its end, the track goes on`() {
        detour()
        assertNull(ride(0, 1_000) { destination(at(5_000.0), 90.0, it) }, "to the side")
        assertNull(ride(5_000, 5_600) { destination(at(it), 90.0, 1_000.0) }, "past the closed stretch")
        val last = (1_000 downTo 0 step 20).firstOrNull { d ->
            repeat(2) { fix(destination(at(5_610.0), 90.0, d.toDouble()), 10.0) }
            RouteNavigator.active.value == null
        }
        assertTrue(last != null && last <= 40, "$last"); screen()
        assertEquals(KEY, repo.activeKey)
    }

    @Test
    fun `straight on through the closed stretch, the track is followed again`() {
        for (reversed in listOf(false, true)) {
            reset(); detour(reversed)
            val m = ride(5_000, if (reversed) 3_000 else 7_000)
            assertTrue(m != null && kotlin.math.abs(m - 5_000) in 100..140, "$m")
            assertEquals(KEY, repo.activeKey); assertEquals(reversed, repo.activeReversed)
            fix(at(m!!.toDouble()), 10.0)
            assertEquals(m.toDouble(), LocationHub.state.value!!.match!!.alongM, 60.0)
        }
    }

    @Test
    fun `up to the barrier and back is no way through`() {
        detour()
        assertNull(ride(5_000, 5_080)); assertNull(ride(5_080, 4_800))
    }

    @Test
    fun `computed again at the barrier, the road stays closed, also after a restart there`() {
        onRoute(); search()
        val before = RouteNavigator.active.value!!
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        screen(); assertNull(ride(5_000, 5_040)); fix(at(5_050.0), 2.0)
        val taken = RouteNavigator.active.value!!
        main { RouteNavigator.recalculate(taken, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== taken && RouteNavigator.busy.value == null }
        fun checkClosed(what: String) {
            assertEquals(taken.avoid.blocked, RouteNavigator.active.value!!.avoid.blocked, what)
            val asked = router.asked!!.blocked
            assertTrue(asked.size >= taken.avoid.blocked.size - 2 && asked.none { distanceMeters(it, at(5_050.0)) < 30 }, "$what: a way out, the rest closed")
        }
        checkClosed("computed again"); screen()
        main { RouteNavigator.restore(context) }; fix(at(5_050.0))
        waitFor("not restarted") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        assertEquals(taken.avoid.blocked.size, RouteNavigator.active.value!!.avoid.blocked.size)
    }

    @Test
    fun `not before the route is there again after a restart`() {
        onRoute()
        main { RouteNavigator.restore(context) }
        search()
        assertTrue(RoadBlocked.state.value is RoadBlocked.State.None)
        assertNull(RouteNavigator.active.value)
    }

    @Test
    fun `behind the closed stretch without having been seen in it`() {
        detour()
        fix(at(5_020.0)); fix(at(5_020.0))
        val m = ride(6_200, 7_000)
        assertTrue(m != null && m <= 6_340, "$m")
        assertEquals(KEY, repo.activeKey)
    }

    @Test
    fun `also after a new route on the way and after a restart`() {
        detour()
        val before = RouteNavigator.active.value!!
        main { RouteNavigator.recalculate(before, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== before && RouteNavigator.busy.value == null }
        screen()
        assertTrue(ride(5_000, 7_000).let { it != null && it <= 5_140 }, "computed again")
        reset(); detour()
        val old = RouteNavigator.active.value
        main { RouteNavigator.restore(context) }; fix(at(5_000.0))
        waitFor("not restarted") { RouteNavigator.active.value.let { it != null && it !== old } && RouteNavigator.busy.value == null }
        screen(); main { RoadBlocked.bind(RouteNavigator.active.value!!, track) }
        assertTrue(ride(5_000, 7_000).let { it != null && it <= 5_140 }, "restarted")
    }

    @Test
    fun `on a route the road is open again for whoever rides through it, also when it is computed further on`() {
        onRoute(); search()
        val before = RouteNavigator.active.value!!
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        screen()
        assertNull(ride(5_000, 5_060)); val taken = RouteNavigator.active.value!!
        main { assertEquals(taken.avoid.blocked, RoadBlocked.stillClosed(taken), "only at the barrier") }
        assertNull(ride(5_080, 5_900))
        main { RouteNavigator.recalculate(taken, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== taken && RouteNavigator.busy.value == null }
        assertEquals(emptyList<GeoPoint>(), router.asked!!.blocked)
    }

    @Test
    fun `no way round - the navigation goes on as before`() {
        onRoute()
        val before = RouteNavigator.active.value
        router.noWayRound = true; search()
        assertEquals("There is no other way.", (RoadBlocked.state.value as RoadBlocked.State.None).reason)
        router.fails = true; search()
        assertEquals("No route found", (RoadBlocked.state.value as RoadBlocked.State.None).reason)
        assertSame(before, RouteNavigator.active.value); assertNull(RouteNavigator.busy.value)
    }

    @Test
    fun `closed up to the end of the track`() {
        main { repo.activeKey = KEY; Navigation.setTrack(track, false, emptyList()) }
        fix(at(track.lengthMeters - 300)); fix(at(track.lengthMeters - 300))
        search()
        assertTrue(RoadBlocked.state.value is RoadBlocked.State.None)
    }

    @Test
    fun `closing the window ends the search`() {
        onRoute()
        val before = RouteNavigator.active.value
        router.gate = CountDownLatch(1)
        main { RoadBlocked.search(router, RouteNavigator.KEY, "", 500.0) }
        assertEquals(RoadBlocked.State.Searching, RoadBlocked.state.value)
        main { RoadBlocked.drop() }
        waitFor("still busy") { RouteNavigator.busy.value == null }
        runBlocking { delay(100) }
        assertNull(RoadBlocked.state.value); assertSame(before, RouteNavigator.active.value)
    }

    @Test
    fun `Update route takes over the options chosen on the way`() {
        onRoute()
        val before = RouteNavigator.active.value!!
        main { RouteNavigator.setProfile(RouteProfile.OFFROAD_HARD); RouteNavigator.setAvoid(RouteAvoid(badWays = true)) }
        main { RouteNavigator.recalculate(before, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== before && RouteNavigator.busy.value == null }
        assertEquals(RouteProfile.ROAD, router.profile, "off the route it stays the profile of this route")
        main { RouteNavigator.update() }
        waitFor("not updated") { RouteNavigator.active.value!!.profile == RouteProfile.OFFROAD_HARD && RouteNavigator.busy.value == null }
        assertTrue(router.asked!!.badWays); assertFalse(router.asked!!.motorways)
    }

    @Test
    fun `the destination stays with a new route to it, by Update route or by a detour, and goes with the end of that one`() {
        onRoute()
        val before = RouteNavigator.active.value!!
        main { RouteNavigator.setProfile(RouteProfile.OFFROAD_LIGHT); RouteNavigator.update() }
        waitFor("not updated") { RouteNavigator.active.value.let { it != null && it !== before } && RouteNavigator.busy.value == null }
        screen(); assertEquals(goal, Destination.place.value, "updated")
        fix(at(5_000.0)); fix(at(5_000.0))
        val updated = RouteNavigator.active.value!!
        search()
        assertEquals(goal, Destination.place.value, "only shown")
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value !== updated }
        screen(); assertEquals(goal, Destination.place.value, "detour taken")
        assertEquals(RouteNavigator.KEY, repo.activeKey)
        main { RouteNavigator.stop() }; screen()
        assertNull(Destination.place.value, "ended"); assertNull(repo.activeKey)
    }

    @Test
    fun `arrived over a detour, the destination goes`() {
        onRoute(); search()
        val before = RouteNavigator.active.value
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        screen()
        fix(at(14_990.0)); fix(at(14_995.0))
        waitFor("not arrived") { RouteNavigator.active.value == null }
        assertNull(Destination.place.value)
    }

    @Test
    fun `restarted with a closed road, the destination and the closed road stay`() {
        onRoute(); search()
        val before = RouteNavigator.active.value
        main { RoadBlocked.take() }
        waitFor("not taken") { RouteNavigator.active.value !== before }
        screen()
        val closed = RouteNavigator.active.value!!.avoid.blocked
        main { RouteNavigator.restore(context) }
        fix(at(5_000.0))
        waitFor("not continued") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        assertEquals(goal, Destination.place.value); assertEquals(closed.size, RouteNavigator.active.value!!.avoid.blocked.size)
    }

    private companion object {
        const val KEY = "Tour.gpx#0"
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
