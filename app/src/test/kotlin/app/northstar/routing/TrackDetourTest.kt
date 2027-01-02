package app.northstar.routing

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.distanceMeters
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** To a fuel station and back to the track: the whole way through [RouteNavigator], with what the screen does played here. */
class TrackDetourTest {
    /** Straight lines. */
    private class Router(override val label: String = "Offline") : RouteProvider {
        @Volatile var fails = false
        @Volatile var asked: RouteAvoid? = null
        /** The road leads past here. */
        @Volatile var via: GeoPoint? = null
        @Volatile var gate: java.util.concurrent.CountDownLatch? = null
        @Volatile var running = 0
        override val online = false
        override fun cancel() { gate?.countDown() }
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            asked = avoid
            if (fails) throw RoutingException("No route")
            check(++running == 1) { "one route at a time" }
            try {
                gate?.await()
                fun leg(a: GeoPoint, b: GeoPoint) = List(21) { TrackPoint(a.lat + (b.lat - a.lat) * it / 20, a.lon + (b.lon - a.lon) * it / 20, null) }
                return Route(via?.let { leg(from, it) + leg(it, to).drop(1) } ?: leg(from, to), emptyList())
            } finally { running-- }
        }
    }

    private val router = Router()
    /** 20 km north; the station is 2 km west of kilometer 5. */
    private val track = straightTrack(n = 201, name = "Tour")
    private val fork = at(5_000.0)
    private val stationAt = destination(fork, 270.0, 2_000.0)
    private val station = NamedPlace("Petrol", "fuel", stationAt.lat, stationAt.lon)
    private var clock = 0L

    private fun at(m: Double) = track.poseAt(m).let { GeoPoint(it.lat, it.lon) }
    private fun main(block: () -> Unit) = runBlocking { withContext(Dispatchers.Main) { block() } }
    private fun fix(p: GeoPoint, speed: Double = 0.0) = main {
        clock += 1000
        Navigation.onFix(GpsFix(p.lat, p.lon, speed, null, 4.0, 1_800_000_000_000L + clock, altitudeM = null, receivedAtMs = clock))
    }.also { main { } } // what collects the state has run

    /** One fix every 25 m. */
    private fun ride(from: GeoPoint, bearing: Double, meters: Double) { var m = 0.0; while (m <= meters) { fix(destination(from, bearing, m), 25.0); m += 25.0 } }

    private fun waitFor(what: String, condition: () -> Boolean) = runBlocking {
        val ok = withTimeoutOrNull(20_000) { while (!withContext(Dispatchers.Main) { condition() }) delay(5) }
        assertTrue(ok != null, what)
    }

    /** What the screen does with a request (RouteSync, TrackSync, NavigationScreen.follow). */
    private fun screen() = main {
        val r = RouteNavigator.followRequest.value ?: return@main
        if (!RouteNavigator.takeRequest(r)) return@main
        repo.activeKey = r.key; repo.activeReversed = r.reversed
        if (r.key != null && r.key != RouteNavigator.KEY) TrackDetour.forget()
        val route = RouteNavigator.active.value?.route?.let { app.northstar.core.gpx.Track("Route", it.points) }
        Navigation.setTrack(if (r.key == RouteNavigator.KEY) route else if (r.key == null) null else track, r.reversed, emptyList(), r.alongM)
    }

    private fun follow(reversed: Boolean = false) = main { repo.activeKey = KEY; repo.activeReversed = reversed; Navigation.setTrack(track, reversed, emptyList()) }

    private fun toStation(to: NamedPlace = station) {
        main { Destination.set(to); RouteNavigator.start(router, to) }
        waitFor("no route to ${to.name}") { RouteNavigator.active.value?.destination == to && RouteNavigator.busy.value == null }
        screen()
    }

    @BeforeEach
    fun reset() {
        main {
            Destination.set(null); RouteNavigator.stop(); TrackDetour.forget(); repo.activeKey = null
            Navigation.setTrack(null, false, emptyList())
            router.gate?.countDown(); router.fails = false; router.via = null; router.gate = null
            RouteNavigator.choosingWayBack(false)
            RouteNavigator.providers = { listOf(router) }
        }
        screen()
    }

    private fun refuel(reversed: Boolean = false) {
        follow(reversed)
        fix(at(4_000.0)); fix(at(4_000.0))
        toStation()
        ride(at(4_000.0), 0.0, 1_000.0)
        ride(fork, 270.0, 1_970.0)
        fix(stationAt); fix(stationAt)
        waitFor("not arrived") { RouteNavigator.active.value == null }
        screen()
    }

    @Test
    fun `there, refuelled, and one tap back in the same direction`() {
        for (reversed in listOf(false, true)) {
            reset(); refuel(reversed)
            assertNull(repo.activeKey); assertNull(Destination.place.value, "its card makes way")
            val back = TrackDetour.back.value!!
            assertEquals(5_000.0, back.turnOff.alongM, 60.0, "where the rider turned off, not where they tapped")
            assertNull(back.nearest)
            main { RouteNavigator.backToTrack(TrackDetour.back.value!!.turnOff) }
            waitFor("no route back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
            screen()
            assertEquals(KEY, RouteNavigator.active.value!!.then!!.key)
            assertNotNull(TrackDetour.state.value, "still there if the rider stops on the way back")
            ride(stationAt, 90.0, 2_000.0)
            waitFor("track not reached") { RouteNavigator.active.value == null }
            screen()
            assertEquals(KEY, repo.activeKey); assertEquals(reversed, repo.activeReversed)
            assertNull(TrackDetour.state.value)
        }
    }

    @Test
    fun `curvy roads to everywhere but a fuel station`() {
        try {
            main { RouteNavigator.setAvoid(RouteAvoid(motorways = true, curvy = true)) }
            follow(); fix(at(4_000.0)); fix(at(4_000.0))
            toStation()
            assertEquals(RouteAvoid(motorways = true), router.asked, "low on fuel, the short way counts")
            assertEquals(router.asked, RouteNavigator.active.value!!.avoid)
            toStation(NamedPlace("Cafe", "cafe", stationAt.lat, stationAt.lon))
            assertEquals(RouteAvoid(motorways = true, curvy = true), router.asked)
        } finally { main { RouteNavigator.setAvoid(RouteAvoid.NONE) } }
    }

    @Test
    fun `kept over a restart at the station`() {
        refuel()
        val before = TrackDetour.state.value!!
        main { TrackDetour.init(context) }
        assertEquals(before, TrackDetour.state.value)
        assertNull(TrackDetour.back.value, "not before the track is read")
        main { TrackDetour.bind(track) }
        assertEquals(5_000.0, TrackDetour.back.value!!.turnOff.alongM, 160.0)
    }

    @Test
    fun `stopped on the way, the way back is offered at once`() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation()
        main { RouteNavigator.stop() }; screen()
        assertNotNull(TrackDetour.back.value)
        // Still at the track: followed right away
        main { RouteNavigator.backToTrack(TrackDetour.back.value!!.turnOff) }; screen()
        assertEquals(KEY, repo.activeKey); assertNull(TrackDetour.state.value)
    }

    @Test
    fun `no route to the station leaves everything as it was`() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        router.fails = true
        main { RouteNavigator.start(router, station) }
        waitFor("still busy") { RouteNavigator.busy.value == null }
        assertNull(TrackDetour.state.value); assertEquals(KEY, repo.activeKey)
    }

    @Test
    fun `only for fuel, and only from a track`() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation(station.copy(name = "Hotel", kind = "hotel"))
        assertNull(TrackDetour.state.value)
        main { RouteNavigator.stop() }; screen()
        toStation()
        assertNull(TrackDetour.state.value)
    }

    @Test
    fun `another station on the way keeps the track`() {
        refuel()
        val other = destination(stationAt, 270.0, 1_000.0).let { NamedPlace("Closed? Next one", "fuel", it.lat, it.lon) }
        toStation(other)
        assertEquals(KEY, TrackDetour.state.value!!.track.key)
        assertEquals(5_000.0, TrackDetour.back.value!!.turnOff.alongM, 60.0)
    }

    @Test
    fun `on the way to a track's start that one is left`() {
        fix(destination(at(0.0), 180.0, 3_000.0)); fix(destination(at(0.0), 180.0, 3_000.0))
        val start = at(0.0).let { NamedPlace("Tour", "Track start", it.lat, it.lon) }
        main { RouteNavigator.start(router, start, RouteNavigator.TrackRef(KEY, false, 0.0)) }
        waitFor("no route") { RouteNavigator.active.value?.destination == start }
        screen()
        toStation()
        assertEquals(RouteNavigator.TrackRef(KEY, false, 0.0), TrackDetour.state.value!!.track)
        main { TrackDetour.bind(track) }
        assertEquals(0.0, TrackDetour.back.value!!.turnOff.alongM, 1.0)
    }

    @Test
    fun `the router is switched off meanwhile, then the track is followed and its warning leads back`() {
        refuel()
        main { RouteNavigator.providers = { emptyList() }; RouteNavigator.backToTrack(TrackDetour.back.value!!.turnOff) }
        screen()
        assertEquals(KEY, repo.activeKey); assertNull(RouteNavigator.active.value)
    }

    @Test
    fun `a failed way back keeps the offer`() {
        refuel(); router.fails = true
        main { RouteNavigator.backToTrack(TrackDetour.back.value!!.turnOff) }
        waitFor("still busy") { RouteNavigator.busy.value == null }
        assertNotNull(TrackDetour.back.value)
    }

    @Test
    fun `a failed way back before the station still leads to the station`() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation()
        ride(at(4_000.0), 0.0, 1_000.0); ride(fork, 270.0, 1_000.0)
        router.fails = true
        main { RouteNavigator.backToTrack(TrackDetour.back.value!!.turnOff) }
        waitFor("still busy") { RouteNavigator.busy.value == null }
        assertEquals(station, RouteNavigator.active.value!!.destination)
        assertEquals(station, Destination.place.value, "its card with “Back to track” and “Stop” stays")
        router.fails = false
        main { RouteNavigator.backToTrack(TrackDetour.back.value!!.turnOff) }
        waitFor("no route back") { RouteNavigator.active.value?.then != null }
        assertNull(Destination.place.value)
    }

    @Test
    fun `forgotten when the app comes back days later`() {
        refuel()
        val prefs = context.getSharedPreferences("trackDetour", 0)
        prefs.edit().putLong("at", System.currentTimeMillis() - 12 * 3_600_000L).commit()
        main { TrackDetour.init(context) }
        assertNotNull(TrackDetour.state.value, "the next morning")
        prefs.edit().putLong("at", System.currentTimeMillis() - 48 * 3_600_000L).commit()
        main { TrackDetour.init(context) }
        assertNull(TrackDetour.state.value)
    }

    @Test
    fun `GPS lost at the station, the way back starts with the next position`() {
        refuel()
        main { Navigation.onFix(GpsFix(stationAt.lat, stationAt.lon, 0.0, null, 4.0, 1_800_000_000_000L + ++clock * 1000, altitudeM = null, receivedAtMs = -60_000)) }
        main { RouteNavigator.backToTrack(TrackDetour.back.value!!.turnOff) }
        assertNull(RouteNavigator.active.value); assertEquals("Waiting for GPS …", RouteNavigator.busy.value)
        assertNotNull(TrackDetour.state.value)
        fix(stationAt)
        waitFor("no route back") { RouteNavigator.active.value?.then != null }
        assertEquals(KEY, RouteNavigator.active.value!!.then!!.key)
    }

    @Test
    fun `a renamed file is found again`() {
        refuel()
        main { TrackDetour.renamed(context) { it.replace("tour.gpx", "alps.gpx") } }
        assertEquals("alps.gpx#0", TrackDetour.state.value!!.track.key)
        main { TrackDetour.init(context) }
        assertEquals("alps.gpx#0", TrackDetour.state.value!!.track.key)
    }

    /** 1 km beside kilometer 3, but the rider goes on to kilometer 5 before turning off. */
    private val beside = destination(at(3_000.0), 270.0, 1_000.0)
    private fun toStationBefore() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation(NamedPlace("Before", "fuel", beside.lat, beside.lon))
        ride(at(4_000.0), 0.0, 1_000.0); ride(fork, 270.0, 1_000.0); ride(destination(fork, 270.0, 1_000.0), 180.0, 2_000.0)
        fix(beside); fix(beside)
        waitFor("not arrived") { RouteNavigator.active.value == null }
        screen()
    }

    @Test
    fun `the road to the nearest point leads past the turn-off, and going on there along the track is enough`() {
        router.via = fork
        toStationBefore(); fix(beside)
        waitFor("not compared") { RouteNavigator.wayBack.value == WayBackCheck.Result.VIA_TURN_OFF }
        val back = TrackDetour.back.value!!
        main { RouteNavigator.backToTrack(back.nearest!!) }
        waitFor("no route back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        screen()
        router.via = null
        ride(beside, 0.0, 2_000.0)
        ride(destination(beside, 0.0, 2_000.0), 90.0, 1_000.0)
        assertNotNull(RouteNavigator.active.value, "the route goes on, back along the track")
        // 60 km/h. As soon as the route counts as left the track is followed: no red "to track" in between
        var m = 17.0
        while (m <= 150.0 && RouteNavigator.active.value != null) {
            fix(destination(fork, 0.0, m), 17.0); m += 17.0
            if (RouteNavigator.active.value != null) assertFalse(LocationHub.state.value!!.match!!.offTrack, "off the route after $m m, on the track")
        }
        assertNull(RouteNavigator.active.value); screen()
        assertEquals(KEY, repo.activeKey)
        ride(at(5_150.0), 0.0, 300.0)
        assertEquals(5_450.0, LocationHub.state.value!!.match!!.alongM, 60.0)
        assertFalse(LocationHub.state.value!!.wrongDirection)
    }

    @Test
    fun `a way back asked for while the ways are compared doesn't wait for that`() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation(NamedPlace("Before", "fuel", beside.lat, beside.lon))
        ride(at(4_000.0), 0.0, 1_000.0); ride(fork, 270.0, 1_000.0); ride(destination(fork, 270.0, 1_000.0), 180.0, 2_000.0)
        router.gate = java.util.concurrent.CountDownLatch(1)
        fix(beside); waitFor("not arrived") { RouteNavigator.active.value == null }; screen(); fix(beside)
        assertEquals(WayBackCheck.Result.CHECKING, RouteNavigator.wayBack.value)
        main { RouteNavigator.backToTrack(TrackDetour.back.value!!.nearest!!) }
        waitFor("no route back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
    }

    @Test
    fun `on the way to the station the ways are compared once the choice is open, and keep their order`() {
        router.via = fork
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation(NamedPlace("Before", "fuel", beside.lat, beside.lon))
        ride(at(4_000.0), 0.0, 1_000.0); ride(fork, 270.0, 1_000.0)
        val corner = destination(fork, 270.0, 1_000.0)
        ride(corner, 180.0, 500.0)
        assertEquals(WayBackCheck.Result.UNKNOWN, RouteNavigator.wayBack.value, "nobody asked")
        val gate = java.util.concurrent.CountDownLatch(1).also { router.gate = it } // else the answer may be there first
        main { RouteNavigator.choosingWayBack(true) }
        assertEquals(WayBackCheck.Result.CHECKING, RouteNavigator.wayBack.value, "not only with the next position")
        gate.countDown()
        waitFor("not compared") { RouteNavigator.wayBack.value == WayBackCheck.Result.VIA_TURN_OFF }
        ride(destination(corner, 180.0, 500.0), 180.0, 500.0)
        assertEquals(WayBackCheck.Result.VIA_TURN_OFF, RouteNavigator.wayBack.value, "the buttons stay where they are")
        assertNotNull(RouteNavigator.active.value, "still on the way to the station")
        main { RouteNavigator.choosingWayBack(false) }
        ride(destination(corner, 180.0, 1_000.0), 180.0, 100.0)
        assertEquals(WayBackCheck.Result.UNKNOWN, RouteNavigator.wayBack.value)
        // Opened again at the station, where it was compared on arrival: no second time
        ride(destination(corner, 180.0, 1_100.0), 180.0, 900.0); fix(beside); fix(beside)
        waitFor("not arrived") { RouteNavigator.active.value == null }; screen(); fix(beside)
        waitFor("not compared") { RouteNavigator.wayBack.value == WayBackCheck.Result.VIA_TURN_OFF }
        main { RouteNavigator.choosingWayBack(true) }
        assertEquals(WayBackCheck.Result.VIA_TURN_OFF, RouteNavigator.wayBack.value)
        main { RouteNavigator.choosingWayBack(false) }
    }

    @Test
    fun `the nearest point leads back too, also on the part ridden already, and stays while standing`() {
        toStationBefore()
        val back = TrackDetour.back.value!!
        val nearest = back.nearest!!
        assertEquals(3_000.0, nearest.alongM, 30.0)
        assertEquals(-2_000.0, back.skippedM, 60.0)
        waitFor("not compared") { RouteNavigator.wayBack.value == WayBackCheck.Result.OWN_WAY }
        repeat(5) { fix(destination(beside, it * 70.0, 10.0)) }
        assertEquals(back, TrackDetour.back.value, "the buttons stay as they are")
        main { RouteNavigator.backToTrack(nearest) }
        waitFor("no route back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        screen()
        ride(beside, 90.0, 1_000.0)
        waitFor("not at the track") { RouteNavigator.active.value == null }
        screen()
        assertEquals(KEY, repo.activeKey)
        ride(at(3_000.0), 0.0, 500.0)
        assertEquals(3_500.0, LocationHub.state.value!!.match!!.alongM, 60.0)
        assertFalse(LocationHub.state.value!!.wrongDirection)
    }

    @Test
    fun `arrived by stopping there, not by riding up to it`() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation()
        val pump = destination(stationAt, 90.0, 50.0) // 50 m before the end of the route
        fix(pump, 10.0); fix(pump, 10.0)
        assertFalse(RouteNavigator.active.value == null)
        fix(pump); fix(pump)
        assertNull(RouteNavigator.active.value)
    }

    private val hotel = station.copy(name = "Hotel", kind = "hotel")

    @Test
    fun `without a track too, the destination goes when the route ends - arrived, stopped, or on to a track`() {
        fix(fork); fix(fork)
        toStation(hotel)
        assertEquals(hotel, Destination.place.value)
        ride(fork, 270.0, 1_990.0)
        waitFor("not arrived") { RouteNavigator.active.value == null }
        assertNull(Destination.place.value, "arrived"); screen()

        fix(fork); fix(fork); toStation(hotel)
        main { RouteNavigator.stop() }; screen()
        assertNull(Destination.place.value, "stopped")

        fix(fork); toStation(hotel)
        val start = at(0.0).let { NamedPlace("Tour", "Track start", it.lat, it.lon) }
        main { RouteNavigator.start(router, start, RouteNavigator.TrackRef(KEY, false, 0.0)) }
        waitFor("no route") { RouteNavigator.active.value?.destination == start }
        assertNull(Destination.place.value, "to a track instead")
    }

    @Test
    fun `a destination chosen meanwhile stays, and so does one whose route is only computed again`() {
        fix(fork); fix(fork)
        toStation(hotel)
        main { RouteNavigator.recalculate(RouteNavigator.active.value!!, app.northstar.location.LocationHub.state.value!!) }
        waitFor("still busy") { RouteNavigator.busy.value == null }
        assertEquals(hotel, Destination.place.value); screen()
        val next = NamedPlace("Cafe", "cafe", fork.lat, fork.lon + 0.1)
        main { Destination.set(next); RouteNavigator.stop() }
        assertEquals(next, Destination.place.value)
    }

    @Test
    fun `parked beside the end of the route counts as arrived, a short stop does not`() {
        fix(fork); fix(fork); toStation(hotel)
        val yard = destination(stationAt, 90.0, 50.0)
        fix(yard, 10.0); repeat(10) { fix(yard) }
        assertNotNull(RouteNavigator.active.value)
        repeat(15) { fix(yard) }
        assertNull(RouteNavigator.active.value); assertNull(Destination.place.value)
    }

    /** The app comes up again during a navigation, at [p]. */
    private fun restartedAt(p: GeoPoint) { main { RouteNavigator.restore(context) }; fix(p) }

    @Test
    fun `switched off on arrival before the end of the route, the destination is gone at the next start`() {
        fix(fork); fix(fork); toStation(hotel)
        restartedAt(destination(stationAt, 90.0, 100.0))
        assertNull(RouteNavigator.active.value); assertNull(Destination.place.value); assertNull(RouteNavigator.busy.value)
    }

    @Test
    fun `switched off on the way, the navigation goes on, and without its router the destination stays`() {
        fix(fork); fix(fork); toStation(hotel)
        restartedAt(fork)
        waitFor("not continued") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        assertEquals(hotel, Destination.place.value); screen()
        main { RouteNavigator.providers = { emptyList() } }
        restartedAt(fork)
        assertNull(RouteNavigator.active.value); assertEquals(hotel, Destination.place.value)
    }

    /** Turned off without a route, the station tapped only just before it: closer than any other destination needs a route. */
    @Test
    fun `a station chosen just before it keeps the track too`() {
        follow()
        ride(at(4_000.0), 0.0, 1_000.0)
        ride(fork, 270.0, 1_880.0)
        toStation() // 120 m before it
        assertEquals(KEY, TrackDetour.state.value!!.track.key)
        ride(destination(fork, 270.0, 1_880.0), 270.0, 100.0)
        fix(stationAt); fix(stationAt)
        waitFor("not arrived") { RouteNavigator.active.value == null }
        screen()
        val back = TrackDetour.back.value!!
        assertEquals(5_000.0, back.turnOff.alongM, 60.0)
        main { RouteNavigator.backToTrack(back.turnOff) }
        waitFor("no route back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
    }

    /** The same a few metres later, where no route is needed any more: following ends, and the way back is offered. */
    @Test
    fun `a station chosen when already there keeps the track too`() {
        follow()
        ride(at(4_000.0), 0.0, 1_000.0)
        ride(fork, 270.0, 1_960.0)
        main { Destination.set(station); RouteNavigator.start(router, station) }
        assertNull(RouteNavigator.active.value); assertNull(RouteNavigator.busy.value)
        assertTrue(RouteNavigator.followRequest.value!!.leave)
        screen()
        assertNull(repo.activeKey); assertNull(Destination.place.value)
        assertEquals(5_000.0, TrackDetour.back.value!!.turnOff.alongM, 60.0)
    }

    /** The red warning leads back: what stays of the station must not hide that the route is there. */
    @Test
    fun `the way back from the red warning takes the station away`() {
        follow()
        ride(at(4_000.0), 0.0, 1_000.0)
        ride(fork, 270.0, 2_000.0)
        main {
            Destination.set(station)
            RouteNavigator.start(router, NamedPlace("Tour", "Back to track", fork.lat, fork.lon), RouteNavigator.TrackRef(KEY, false, 5_000.0))
        }
        waitFor("no way back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        assertNull(Destination.place.value)
    }

    /** The ✕ of the station's card, still there beside the way back: it took the whole route along, without a word. */
    @Test
    fun `taking another destination off the map leaves the way back alone`() {
        follow()
        ride(at(4_000.0), 0.0, 1_000.0)
        ride(fork, 270.0, 2_000.0)
        val back = NamedPlace("Tour", "Back to track", fork.lat, fork.lon); val tour = RouteNavigator.TrackRef(KEY, false, 5_000.0)
        main { RouteNavigator.start(router, back, tour) }
        waitFor("no way back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
        screen()
        main { Destination.set(station); RouteNavigator.removeDestination() }
        assertNull(Destination.place.value)
        assertEquals(tour, RouteNavigator.active.value!!.then)
        screen()
        assertEquals(RouteNavigator.KEY, repo.activeKey, "still followed")
        // Also while it is worked out
        main { RouteNavigator.stop() }
        router.gate = java.util.concurrent.CountDownLatch(1)
        main { Destination.set(station); RouteNavigator.start(router, back, tour); RouteNavigator.removeDestination() }
        assertNotNull(RouteNavigator.busy.value)
        router.gate!!.countDown()
        waitFor("no way back") { RouteNavigator.active.value?.then == tour }
    }

    @Test
    fun `taking the destination off the map ends the navigation there`() {
        follow(); fix(at(4_000.0)); fix(at(4_000.0))
        toStation()
        main { RouteNavigator.removeDestination() }
        assertNull(RouteNavigator.active.value); assertNull(Destination.place.value)
    }

    /** The whole ride with the GPS's own positions: wherever the rider is, the arrow is there and never somewhere on the track. */
    @Test
    fun `the arrow stays where the GPS is, to the station and back`() {
        var worst = 0.0
        fun check(p: GeoPoint, speed: Double = 14.0) {
            fix(p, speed)
            val d = LocationHub.state.value!!.display
            worst = maxOf(worst, distanceMeters(p, GeoPoint(d.lat, d.lon)))
        }
        fun go(from: GeoPoint, bearing: Double, meters: Double) { var m = 0.0; while (m <= meters) { check(destination(from, bearing, m)); m += 14.0 } }
        for (nearest in listOf(false, true)) for (detour in listOf(0.0, 400.0)) {
            reset()
            follow()
            go(at(4_000.0), 0.0, 1_000.0)
            go(fork, 270.0, 1_000.0) // turned off before the station is chosen
            toStation()
            go(destination(fork, 270.0, 1_000.0), 270.0, 980.0)
            repeat(40) { check(stationAt, 0.0) }
            waitFor("not arrived") { RouteNavigator.active.value == null }
            screen()
            repeat(5) { check(stationAt, 0.0) }
            val b = TrackDetour.back.value!!
            main { RouteNavigator.backToTrack(if (nearest) b.nearest ?: b.turnOff else b.turnOff) }
            waitFor("no way back") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
            screen()
            // By the road shown, and by another one beside it
            val start = destination(stationAt, 180.0, detour)
            go(stationAt, 180.0, detour)
            go(start, 90.0, 2_000.0)
            screen()
            go(destination(fork, 180.0, detour), 0.0, 1_000.0)
            screen()
        }
        assertTrue(worst < 21.0, "arrow $worst m from the GPS")
    }

    companion object {
        private const val KEY = "tour.gpx#0"

        @TempDir @JvmStatic lateinit var dir: File
        private lateinit var repo: GpxRepository
        private lateinit var context: FakeContext

        @BeforeAll @JvmStatic
        fun init() {
            MainThread.install()
            context = FakeContext(dir)
            repo = GpxRepository(context)
            runBlocking { withContext(Dispatchers.Main) { RouteNavigator.init(context) } }
        }

        @AfterAll @JvmStatic
        fun end() { Navigation.reset() }
    }
}
