package app.northstar.device

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.MainActivity
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.GpsFix
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.search.NamedPlace
import app.northstar.gpx.GpxRepository
import app.northstar.guide.Screen
import app.northstar.location.FixSource
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.module.RouteProvider
import app.northstar.routing.RouteNavigator
import app.northstar.search.Destination
import app.northstar.settings.ScreenOrientation
import app.northstar.settings.Settings
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The small card of a destination while a route leads back to the track: neither a tap on it nor its ✕ may end that route. */
@RunWith(AndroidJUnit4::class)
class DestinationCardDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val screen by lazy { Screen(instrumentation, File(context.cacheDir, "destination")) }
    private val repo = GpxRepository(context)
    private val providers = RouteNavigator.providers
    private lateinit var app: ActivityScenario<MainActivity>

    /** Straight lines. */
    private object Router : RouteProvider {
        override val label = "Offline"
        override val online = false
        override fun cancel() = Unit
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid) =
            Route(List(21) { TrackPoint(from.lat + (to.lat - from.lat) * it / 20, from.lon + (to.lon - from.lon) * it / 20, null) }, emptyList())
    }

    @Before
    fun open() {
        val entry = repo.importFile(File(context.cacheDir, "Tour.gpx").apply { writeText(TOUR) })
        repo.activeKey = entry.trackKey(0); repo.activeReversed = false
        Settings(context).orientation = ScreenOrientation.LANDSCAPE
        RouteNavigator.providers = { listOf(Router) }
        app = ActivityScenario.launch(MainActivity::class.java)
        screen.waitFor("Settings", 30_000)
        repeat(3) { if (screen.shows("Back")) screen.back() } // no maps yet: the menu can open by itself
    }

    @After
    fun close() {
        instrumentation.runOnMainSync { RouteNavigator.stop(); Destination.set(null); RouteNavigator.providers = providers }
        NavService.stopSimulation(context)
        app.close()
    }

    @Test
    fun theWayBackGoesOn() {
        standAt(40.005, -39.985) // 1.3 km beside the track
        screen.waitUntil("the position") { LocationHub.state.value?.match != null }
        val tour = RouteNavigator.TrackRef(repo.activeKey!!, false, 550.0)
        instrumentation.runOnMainSync { RouteNavigator.start(Router, NamedPlace("Tour", "Back to track", 40.005, -40.0), tour) }
        screen.waitUntil("the way back") { RouteNavigator.active.value != null && repo.activeKey == RouteNavigator.KEY }
        instrumentation.runOnMainSync { Destination.set(NamedPlace("Petrol", "fuel", 40.01, -39.985)) }

        screen.tap("Petrol")
        screen.waitFor("Navigate")
        assertEquals(tour, RouteNavigator.active.value?.then)
        screen.tap("Remove destination")
        screen.waitUntil("the card gone") { Destination.place.value == null }
        screen.pause(1_500)
        assertEquals(tour, RouteNavigator.active.value?.then)
        assertEquals(RouteNavigator.KEY, repo.activeKey)
    }

    private fun standAt(lat: Double, lon: Double) = NavService.replay(context, object : FixSource {
        override fun start(scope: CoroutineScope, onFix: (GpsFix) -> Unit, onFinished: () -> Unit): Job = scope.launch {
            while (true) {
                onFix(
                    GpsFix(
                        lat = lat, lon = lon, speedMps = 0.0, bearingDeg = null, accuracyM = 4.0,
                        timeMillis = System.currentTimeMillis(), simulated = true, receivedAtMs = SystemClock.elapsedRealtime(),
                    ),
                )
                delay(1_000)
            }
        }
    })

    private companion object {
        /** 2 km north, in the Atlantic. */
        val TOUR = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Tour</name><trkseg>""" +
            (0..20).joinToString("") { """<trkpt lat="${40.0 + it * 0.0009}" lon="-40.0"/>""" } + "</trkseg></trk></gpx>"
    }
}
