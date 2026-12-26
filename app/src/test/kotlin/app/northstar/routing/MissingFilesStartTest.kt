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
        val needs = mapOf(A to listOf("E10_N45"), B to listOf("E10_N45", "E10_N50"), C to listOf("E15_N50"))
        override val label = "Offline"
        override val online = false
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            val missing = needs.entries.first { it.key.lat == to.lat }.value - stored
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
        repo.activeKey = null
        Navigation.onFix(GpsFix(46.0, 14.0, 0.0, 0.0, 3.0, 1_800_000_000_000L, altitudeM = null, receivedAtMs = 0))
    }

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
        waitFor("not missing ${files.toList()}") { RouteNavigator.missingFiles.value == files.toList() && RouteNavigator.busy.value == null }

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
        assertEquals(listOf("E10_N50"), RouteNavigator.missingFiles.value, "the card still says what is loading")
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
        waitFor("the files still count as missing") { RouteNavigator.missingFiles.value.isEmpty() }
        assertEquals(A, RouteNavigator.active.value?.destination)
        assertEquals(null, RouteNavigator.busy.value)

        navigate(C); misses("E15_N50")
        download(Phase.DOWNLOADING, "E15_N50")
        main { Destination.set(A) }
        download(Phase.DONE, "E15_N50")
        waitFor("the files still count as missing") { RouteNavigator.missingFiles.value.isEmpty() }
        assertEquals(A, RouteNavigator.active.value?.destination)
        assertEquals(null, RouteNavigator.busy.value)
    }

    @Test
    fun `the message says where the download is`() {
        main { Destination.set(A) }
        assertTrue("Download routing files" in RouteNavigator.missingFilesText())
        main { Destination.set(null) } // to a track's start: its dialog has closed, no card is on the map
        assertTrue("again" in RouteNavigator.missingFilesText())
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
        private val mainThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

        @BeforeAll @JvmStatic
        fun init() {
            Dispatchers.setMain(mainThread)
            val context = FakeContext(dir)
            repo = GpxRepository(context)
            runBlocking { withContext(Dispatchers.Main) { RouteNavigator.init(context) } }
        }

        @AfterAll @JvmStatic
        fun end() { Navigation.reset(); Dispatchers.resetMain(); mainThread.close() }
    }
}
