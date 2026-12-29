package app.northstar.routing

import app.northstar.core.GeoPoint
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.GpsFix
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.core.search.NamedPlace
import app.northstar.download.DownloadHub
import app.northstar.download.DownloadJob
import app.northstar.download.DownloadRequest
import app.northstar.download.Phase
import app.northstar.gpx.GpxRepository
import app.northstar.location.LocationHub
import app.northstar.location.Navigation
import app.northstar.module.RouteProvider
import app.northstar.search.Destination
import app.northstar.testing.FakeContext
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The route starts by itself once its missing routing files are loaded: the whole way through [RouteNavigator]. */
@OptIn(ExperimentalCoroutinesApi::class)
class MissingFilesStartTest {
    /** Offline router: a route needs [needs] of its destination, and fails while one of them is not in [stored]. */
    private class Router : RouteProvider {
        @Volatile var stored = emptySet<String>()
        /** Happens once while the router works and has already looked for its files. */
        @Volatile var atWork: (() -> Unit)? = null
        val needs = mapOf(A to listOf("E10_N45"), B to listOf("E10_N45", "E10_N50"), C to listOf("E15_N50"))
        override val label = "Offline"
        override val online = false
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            val missing = needs.entries.first { it.key.lat == to.lat }.value - stored
            atWork?.let { meanwhile -> atWork = null; meanwhile() }
            if (missing.isNotEmpty()) throw RoutingException("files missing", missingFiles = missing)
            return Route(listOf(TrackPoint(from.lat, from.lon, null), TrackPoint(to.lat, to.lon, null)), emptyList())
        }
    }

    private val router = Router()

    @BeforeEach
    fun reset() = main {
        DownloadHub.jobs.value.filter { it.active }.forEach { DownloadHub.put(it.copy(phase = Phase.FAILED)) }
        DownloadHub.clearFinished()
        Destination.set(null)
        RouteNavigator.stop()
        RouteNavigator.dropReady()
        RouteNavigator.screen = this
        RouteNavigator.providers = { listOf(router) }
        RouteNavigator.storedFiles = { router.stored }
        repo.activeKey = null
        Navigation.onFix(GpsFix(46.0, 14.0, 0.0, 0.0, 3.0, 1_800_000_000_000L, altitudeM = null, receivedAtMs = 0))
    }

    private var second = 0
    private fun fix(receivedAtMs: Long) = main { Navigation.onFix(GpsFix(46.0, 14.0, 0.0, 0.0, 3.0, 1_800_000_000_000L + ++second * 1000, altitudeM = null, receivedAtMs = receivedAtMs)) }

    /** On the main thread, as every tap. */
    private fun main(block: () -> Unit) = runBlocking { withContext(Dispatchers.Main) { block() } }

    private fun waitFor(what: String, condition: () -> Boolean) = runBlocking {
        val ok = withTimeoutOrNull(3_000) { while (!withContext(Dispatchers.Main) { condition() }) delay(5) }
        assertTrue(ok != null, "$what – to ${RouteNavigator.active.value?.destination?.name}, missing ${RouteNavigator.missingFiles.value}")
    }

    private fun navigate(to: NamedPlace) = main { Destination.set(to); RouteNavigator.start(router, to) }

    private fun arrives(to: NamedPlace) {
        waitFor("no route to ${to.name}") { RouteNavigator.active.value?.destination == to && RouteNavigator.busy.value == null }
        // What the screen does with the request (RouteSync)
        main { repo.activeKey = RouteNavigator.KEY }
    }

    private fun misses(vararg files: String) =
        waitFor("not missing ${files.toList()}") { RouteNavigator.missingFiles.value?.names == files.toList() && RouteNavigator.busy.value == null }

    private fun download(phase: Phase, vararg files: String, forMap: String = "for this route") = main {
        if (phase == Phase.DONE) router.stored += files
        DownloadHub.put(DownloadJob(DownloadRequest.Companion("Routing files", forMap, files.toList()), phase))
    }

    @Test
    fun `without a navigation under way`() {
        navigate(B); misses("E10_N45", "E10_N50")
        download(Phase.DOWNLOADING, "E10_N45", "E10_N50")
        download(Phase.DONE, "E10_N45", "E10_N50")
        arrives(B)
    }

    @Test
    fun `while another destination is still navigated to`() {
        router.stored = setOf("E10_N45")
        navigate(A); arrives(A)
        navigate(B); misses("E10_N50")
        download(Phase.DOWNLOADING, "E10_N50")
        download(Phase.DONE, "E10_N50")
        arrives(B)
    }

    @Test
    fun `also when the route under way was computed again meanwhile`() {
        router.stored = setOf("E10_N45")
        navigate(A); arrives(A)
        navigate(B); misses("E10_N50")
        download(Phase.DOWNLOADING, "E10_N50")
        val before = RouteNavigator.active.value!!
        main { RouteNavigator.recalculate(before, LocationHub.state.value!!) }
        waitFor("not computed again") { RouteNavigator.active.value !== before && RouteNavigator.busy.value == null }
        assertEquals(listOf("E10_N50"), RouteNavigator.missingFiles.value?.names, "the card still says what is loading")
        download(Phase.DONE, "E10_N50")
        arrives(B)
    }

    @Test
    fun `after another tap on Offline when one of two files was there`() {
        navigate(B); misses("E10_N45", "E10_N50")
        download(Phase.DOWNLOADING, "E10_N45", "E10_N50")
        router.stored = setOf("E10_N45")
        navigate(B); misses("E10_N50")
        download(Phase.DONE, "E10_N45", "E10_N50")
        arrives(B)
    }

    @Test
    fun `when the download ends while the router is still at work`() {
        download(Phase.DOWNLOADING, "E10_N45", "E10_N50")
        router.atWork = { download(Phase.DONE, "E10_N45", "E10_N50") }
        navigate(B)
        arrives(B)
    }

    @Test
    fun `not again and again when a loaded file is of no use`() {
        download(Phase.DONE, "E10_N45", "E10_N50")
        router.stored = emptySet()
        navigate(B); misses("E10_N45", "E10_N50")
        runBlocking { delay(200) }
        misses("E10_N45", "E10_N50")
    }

    @Test
    fun `also when the files come with a map`() {
        navigate(A); misses("E10_N45")
        download(Phase.DOWNLOADING, "E5_N45", "E10_N45", forMap = "Austria")
        download(Phase.DONE, "E5_N45", "E10_N45", forMap = "Austria")
        arrives(A)
    }

    @Test
    fun `not after the rider chose something else`() {
        router.stored = setOf("E10_N45")
        navigate(A); arrives(A)
        navigate(B); misses("E10_N50")
        download(Phase.DOWNLOADING, "E10_N50")
        main { repo.activeKey = "other.gpx#0" }
        download(Phase.DONE, "E10_N50")
        waitFor("the files still count as missing") { RouteNavigator.missingFiles.value == null }
        assertEquals(A, RouteNavigator.active.value?.destination)
        assertEquals(null, RouteNavigator.busy.value)

        navigate(C); misses("E15_N50")
        download(Phase.DOWNLOADING, "E15_N50")
        main { Destination.set(A) }
        download(Phase.DONE, "E15_N50")
        waitFor("the files still count as missing") { RouteNavigator.missingFiles.value == null }
        assertEquals(A, RouteNavigator.active.value?.destination)
        assertEquals(null, RouteNavigator.busy.value)
    }

    private val saved get() = WaitingRoute.read(context.getSharedPreferences(WaitingRoute.PREFS, 0))

    /** As after a new start of the app: nothing in memory, [w] saved. */
    private fun restartWith(w: WaitingRoute) {
        router.stored = setOf("E10_N45")
        navigate(A); arrives(A)
        main { RouteNavigator.stop(); repo.activeKey = null; Destination.set(w.goal.destination); w.write(context.getSharedPreferences(WaitingRoute.PREFS, 0)) }
    }

    private fun restore() = runBlocking { withContext(Dispatchers.Main) { RouteNavigator.restoreWaiting() } }
    private val waitsForB = WaitingRoute("Offline", RouteGoal(B), listOf("E10_N45", "E10_N50"))

    @Test
    fun `saved from the start of the download until the route starts`() {
        navigate(B); misses("E10_N45", "E10_N50")
        assertEquals(null, saved, "nothing loaded yet: no question after a restart")
        download(Phase.DOWNLOADING, "E10_N45", "E10_N50")
        waitFor("not saved") { saved?.goal == RouteGoal(B) }
        download(Phase.DONE, "E10_N45", "E10_N50")
        arrives(B)
        assertEquals(null, saved); assertEquals(null, RouteNavigator.ready.value)
    }

    @Test
    fun `asks when the app was closed while loading`() {
        navigate(B); misses("E10_N45", "E10_N50")
        download(Phase.DOWNLOADING, "E10_N45", "E10_N50")
        main { RouteNavigator.screen = null }
        download(Phase.DONE, "E10_N45", "E10_N50")
        waitFor("no question") { RouteNavigator.ready.value?.goal == RouteGoal(B) }
        assertEquals(null, RouteNavigator.active.value); assertTrue(saved != null, "also if Android ends the app before it is answered")
        main { RouteNavigator.startReady() }
        arrives(B)
        assertEquals(null, saved)
    }

    @Test
    fun `asks after a restart, and no means no`() {
        restartWith(waitsForB); router.stored = setOf("E10_N45", "E10_N50")
        restore()
        assertEquals(RouteGoal(B), RouteNavigator.ready.value?.goal); assertEquals(null, RouteNavigator.active.value)
        main { RouteNavigator.dropReady() }
        restore()
        assertEquals(null, RouteNavigator.ready.value)
    }

    @Test
    fun `the route waits for a position after a restart`() {
        restartWith(waitsForB); router.stored = setOf("E10_N45", "E10_N50")
        restore()
        fix(receivedAtMs = -60_000)
        main { RouteNavigator.startReady() }
        assertTrue(RouteNavigator.busy.value!!.startsWith("Waiting for GPS")); assertEquals(null, RouteNavigator.active.value)
        fix(receivedAtMs = 0)
        arrives(B)
    }

    @Test
    fun `cancelled while waiting for a position`() {
        restartWith(waitsForB); router.stored = setOf("E10_N45", "E10_N50")
        restore()
        fix(receivedAtMs = -60_000)
        main { RouteNavigator.startReady(); RouteNavigator.cancelRouting() }
        fix(receivedAtMs = 0)
        main { }
        assertEquals(null, RouteNavigator.busy.value); assertEquals(null, RouteNavigator.active.value)
    }

    /** The GPS is lost: its last position stays in the state, a minute old. */
    private fun loseGps() { router.stored = setOf("E10_N45", "E10_N50", "E15_N50"); fix(receivedAtMs = -60_000) }

    @Test
    fun `a new route never starts at the place where the GPS was lost`() {
        loseGps()
        navigate(B)
        assertTrue(RouteNavigator.busy.value!!.startsWith("Waiting for GPS")); assertEquals(null, RouteNavigator.active.value)
        main { Navigation.onFix(GpsFix(46.5, 14.5, 0.0, 0.0, 3.0, 1_800_000_900_000L, altitudeM = null, receivedAtMs = 0)) }
        arrives(B)
        assertEquals(46.5, RouteNavigator.active.value!!.route.points.first().lat, "from where the GPS came back")
    }

    @Test
    fun `without GPS the last wish counts`() {
        loseGps()
        navigate(B); navigate(C)
        fix(receivedAtMs = 0)
        arrives(C)
    }

    @Test
    fun `a route waiting for GPS can be cancelled, and ends when the rider follows something else`() {
        loseGps()
        navigate(B)
        main { RouteNavigator.cancelRouting() }
        fix(receivedAtMs = 0)
        main { }
        assertEquals(null, RouteNavigator.busy.value); assertEquals(null, RouteNavigator.active.value)

        loseGps()
        navigate(B)
        main { repo.activeKey = "other.gpx#0" }
        fix(receivedAtMs = 0)
        main { }
        assertEquals(null, RouteNavigator.busy.value); assertEquals(null, RouteNavigator.active.value)
    }

    @Test
    fun `an interrupted download is offered again after a restart, then asks`() {
        restartWith(waitsForB)
        restore()
        assertEquals(null, RouteNavigator.ready.value)
        assertEquals(listOf("E10_N50"), RouteNavigator.missingFiles.value?.names, "only what is still missing")
        download(Phase.DOWNLOADING, "E10_N50")
        waitFor("not saved") { saved?.files == listOf("E10_N50") }
        download(Phase.DONE, "E10_N50")
        waitFor("no question") { RouteNavigator.ready.value?.goal == RouteGoal(B) }
        assertEquals(null, RouteNavigator.active.value)
    }

    @Test
    fun `no question for a destination that was removed`() {
        restartWith(waitsForB); router.stored = setOf("E10_N45", "E10_N50")
        main { Destination.set(null) }
        restore()
        assertEquals(null, RouteNavigator.ready.value); assertEquals(null, saved)
    }

    @Test
    fun `a track to follow on arrival is kept`() {
        val w = WaitingRoute("Offline", RouteGoal(NamedPlace("T", "Track start", 51.0, 14.0), RouteNavigator.TrackRef("t.gpx#0", true)), listOf("E10_N50"))
        restartWith(w)
        assertEquals(w.copy(restored = true), saved)
    }

    @Test
    fun `the message says where the download is`() {
        assertTrue("Download routing files" in RouteNavigator.missingFilesText(null))
        // To a track's start: its dialog has closed, the button is not on the map
        assertTrue("again" in RouteNavigator.missingFilesText(RouteNavigator.TrackRef("t.gpx#0", false)))
    }

    @Test
    fun `the hint belongs to the destination it was found for`() {
        navigate(B); misses("E10_N45", "E10_N50")
        main { Destination.set(null); RouteNavigator.stop() } // the X on the card
        val goal = RouteNavigator.missingFiles.value!!.goal
        assertFalse(goal.isSame(RouteGoal(A)), "another point would offer a download it doesn't need")
        assertTrue(goal.isSame(RouteGoal(B.copy(name = "renamed"))), "the same point again still offers it")
        assertFalse(goal.isSame(RouteGoal(B, RouteNavigator.TrackRef("t.gpx#0", false))))
    }

    @Test
    fun `a track is joined at its start or from here`() {
        val ref = RouteNavigator.TrackRef("t.gpx#0", false)
        val here = RouteGoal(NamedPlace("T", "Track", 47.0, 14.0), ref)
        assertTrue(here.isSame(RouteGoal(NamedPlace("T", "Track", 47.001, 14.0), ref)), "the nearest point moves with the rider")
        assertFalse(here.isSame(RouteGoal(NamedPlace("T", "Track start", 50.0, 14.0), ref)))
        assertFalse(here.isSame(here.copy(then = ref.copy(reversed = true))))
    }

    @Test
    fun `files for two destinations are two downloads`() {
        val a = DownloadRequest.Companion("Routing files", "for this route", listOf("E10_N45"))
        assertTrue(a.id != a.copy(names = listOf("E15_N50")).id, "the second would be dropped while the first is loading")
    }

    companion object {
        private val A = NamedPlace("A", "Place", 47.0, 14.0)
        private val B = NamedPlace("B", "Place", 51.0, 14.0)
        private val C = NamedPlace("C", "Place", 52.0, 16.0)

        @TempDir @JvmStatic lateinit var dir: File
        private lateinit var repo: GpxRepository
        private lateinit var context: FakeContext
        private val mainThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

        @BeforeAll @JvmStatic
        fun init() {
            Dispatchers.setMain(mainThread)
            context = FakeContext(dir)
            repo = GpxRepository(context)
            runBlocking { withContext(Dispatchers.Main) { RouteNavigator.init(context) } }
        }

        @AfterAll @JvmStatic
        fun end() { Navigation.reset(); Dispatchers.resetMain(); mainThread.close() }
    }
}
