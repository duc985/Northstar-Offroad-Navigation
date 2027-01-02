package app.northstar.routing

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.TrackJoin
import app.northstar.core.nav.poseAt
import app.northstar.core.route.Maneuver
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RouteStep
import app.northstar.core.search.NamedPlace
import app.northstar.gpx.GpxRepository
import app.northstar.location.Navigation
import app.northstar.module.RouteProvider
import app.northstar.testing.FakeContext
import app.northstar.testing.FakeStore
import app.northstar.testing.MainThread
import app.northstar.testing.gpxXml
import app.northstar.testing.way
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mapsforge.core.model.BoundingBox

/**
 * "Back to track" from the south to a turn-off on a roundabout of the map, which the track crosses from west to east: through
 * [RouteNavigator], with the track read from its file and the roundabout from the map.
 */
class OntoTrackTest {
    private val place = polar(200.0, 15.0)

    /** As BRouter does it: once around to the place, and the exits passed on the way. */
    private val router = object : RouteProvider {
        override val label = "Offline"
        override val online = false
        override fun cancel() {}
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            val points = listOf(from, polar(180.0, 100.0)) + (0..34).map { polar(180.0 - it * 10, 15.0) }
            return Route(points.map { TrackPoint(it.lat, it.lon) }, listOf(RouteStep(2, Maneuver.ROUNDABOUT, exit = 4)))
        }
    }

    private fun main(block: () -> Unit) = runBlocking { withContext(Dispatchers.Main) { block() } }
    private var clock = 0L
    private fun fix(p: GeoPoint, speed: Double) = main {
        clock += 1000
        Navigation.onFix(GpsFix(p.lat, p.lon, speed, null, 4.0, 1_800_000_000_000L + clock, altitudeM = null, receivedAtMs = clock))
    }.also { main { } }

    private fun screen() = main {
        val r = RouteNavigator.followRequest.value ?: return@main
        if (!RouteNavigator.takeRequest(r)) return@main
        repo.activeKey = r.key
        Navigation.setTrack(if (r.key == RouteNavigator.KEY) RouteNavigator.active.value!!.route.toTrack("Route") else if (r.key == null) null else track, r.reversed, emptyList(), r.alongM)
    }

    private fun backToTrack(): Route {
        main { RouteNavigator.providers = { listOf(router) } }
        fix(polar(180.0, 400.0), 0.0); fix(polar(180.0, 400.0), 0.0)
        main { RouteNavigator.start(router, NamedPlace("Tour", "Back to track", place.lat, place.lon), RouteNavigator.TrackRef(KEY, false, placeM)) }
        runBlocking { assertNotNull(withTimeoutOrNull(20_000) { while (withContext(Dispatchers.Main) { RouteNavigator.active.value == null || RouteNavigator.busy.value != null }) delay(5) }, "no route") }
        return RouteNavigator.active.value!!.route
    }

    private val placeM get() = TrackJoin.nearest(track, place.lat, place.lon)!!.alongM

    @AfterEach fun reset() { main { RouteNavigator.stop() }; StopFinder.store = null }

    @Test
    fun `the route leaves the roundabout with the track, which is followed from there`() {
        StopFinder.store = map
        val r = backToTrack(); screen()
        assertEquals(listOf(Maneuver.ROUNDABOUT, Maneuver.ARRIVE), r.steps.map { it.maneuver }); assertNull(r.steps[0].exit, "the map counts, to the exit of the track")
        assertTrue(distanceMeters(r.points.last().toGeoPoint(), polar(90.0, 60.0)) < 8.0)
        assertEquals(placeM, RouteNavigator.active.value!!.then!!.alongM!!, 0.1, "computed again it leads to the same place")
        val line = r.toTrack("r")
        var m = 0.0
        while (m < line.lengthMeters && RouteNavigator.active.value != null) { line.poseAt(m).let { fix(GeoPoint(it.lat, it.lon), 8.0) }; m += 8.0 }
        assertNull(RouteNavigator.active.value, "track not reached")
        assertTrue(m > 385 + 23, "only behind the ring: $m")
        val request = RouteNavigator.followRequest.value!!
        assertEquals(KEY, request.key); assertEquals(r.ontoTrackM!!, request.alongM!!, 0.1)
    }

    @Test
    fun `without a map or the track's file the route stays as the router made it`() {
        assertEquals(4, backToTrack().steps[0].exit)
        StopFinder.store = map
        val route = RouteNavigator.active.value!!.route
        assertEquals(route, RouteNavigator.ontoTrack(route, RouteNavigator.TrackRef("gone.gpx#0", false, placeM)))
        assertEquals(route, RouteNavigator.ontoTrack(route, RouteNavigator.TrackRef("tour.gpx#7", false, placeM)))
        assertEquals(route, RouteNavigator.ontoTrack(route, null))
    }

    companion object {
        private const val KEY = "tour.gpx#0"
        private val middle = GeoPoint(46.0, 14.5)
        private fun polar(deg: Double, r: Double) = destination(middle, (deg + 360) % 360, r)
        private fun pairs(p: List<GeoPoint>) = p.map { it.lat to it.lon }
        private val map: FakeStore = FakeStore(BoundingBox(45.4, 13.4, 46.9, 16.6), ways = {
            (listOf(0.0, 90.0, 180.0, 270.0).map { way(pairs(listOf(polar(it, 15.0), polar(it, 500.0))), "highway" to "primary") } +
                way(pairs((0..16).map { polar(-it * 22.5, 15.0) }), "highway" to "primary", "oneway" to "yes")).toMutableList()
        })

        @TempDir @JvmStatic lateinit var dir: File
        private lateinit var repo: GpxRepository
        private lateinit var track: Track

        @BeforeAll @JvmStatic
        fun init() {
            MainThread.install()
            val context = FakeContext(dir)
            repo = GpxRepository(context)
            // In from the west, a quarter and another one around, out to the east
            val file = File(repo.folder, "tour.gpx")
            file.writeText(gpxXml("Tour", pairs(listOf(polar(270.0, 1_000.0)) + (0..18).map { polar(270.0 - it * 10, 15.0) } + polar(90.0, 1_000.0))))
            track = file.inputStream().use { GpxParser.parse(it) }.tracks.single()
            runBlocking { withContext(Dispatchers.Main) { RouteNavigator.init(context) } }
        }

        @AfterAll @JvmStatic
        fun end() { Navigation.reset() }
    }
}
