package app.northstar.device

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.MainActivity
import app.northstar.core.angleDiff
import app.northstar.core.gpx.Track
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.poseAt
import app.northstar.gpx.GpxRepository
import app.northstar.guide.Screen
import app.northstar.location.FixSource
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.settings.ScreenOrientation
import app.northstar.settings.Settings
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mapsforge.map.android.view.MapView

/**
 * A ride along a made-up track with two stages in the Atlantic, on the real map view: auto-zoom glides instead of jumping,
 * the map stays still while standing in a bend, and following ends behind the last point.
 */
@RunWith(AndroidJUnit4::class)
class RideDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val screen by lazy { Screen(instrumentation, File(context.cacheDir, "ride")) }
    private val repo = GpxRepository(context)
    private lateinit var stages: List<Track>
    private lateinit var app: ActivityScenario<MainActivity>

    @Before
    fun open() {
        val entry = repo.importFile(File(context.cacheDir, "Stages.gpx").apply { writeText(STAGES) })
        stages = entry.gpx.tracks
        repo.activeKey = entry.trackKey(0); repo.activeReversed = false
        Settings(context).apply { orientation = ScreenOrientation.LANDSCAPE; autoZoom = true; trackUp = true }
        app = ActivityScenario.launch(MainActivity::class.java)
        screen.waitFor("Settings", 30_000)
        repeat(3) { if (screen.shows("Back")) screen.back() } // no maps yet: the menu can open by itself
    }

    @After
    fun close() {
        NavService.stopSimulation(context)
        app.close()
    }

    @Test
    fun zoomGlidesWithTheSpeed() {
        ride { stand(12); go(40.0, 20) }
        restsAt(17)
        val seen = mutableListOf(17.0)
        val end = SystemClock.elapsedRealtime() + 40_000
        while (seen.last() != 16.0 && SystemClock.elapsedRealtime() < end) { zoom().let { if (it != seen.last()) seen += it }; pause(15) }
        assertTrue("jumped: $seen", seen.any { it > 16.02 && it < 16.98 })
        assertEquals("not steadily: $seen", seen.sortedDescending(), seen)
        restsAt(16)
    }

    /** A finger on the map in the middle of the glide: a whole level again, and the ride goes on. */
    @Test
    fun touchDuringTheGlide() {
        ride { stand(12); go(40.0, 25) }
        restsAt(17)
        val end = SystemClock.elapsedRealtime() + 40_000
        while (zoom() == 17.0 && SystemClock.elapsedRealtime() < end) pause(10)
        screen.device.click(screen.device.displayWidth / 3, screen.device.displayHeight / 3)
        restsAt(16)
        val before = LocationHub.state.value!!.fix
        pause(2_500)
        assertTrue("the ride stopped", LocationHub.state.value!!.fix !== before)
        assertEquals(16.0, zoom(), 0.0)
    }

    @Test
    fun mapStaysStillWhileStandingInABend() {
        // Stops in the bend; there the GPS wanders 6 m to and fro along the track
        ride { go(40.0, 1_000, untilM = BEND_M); stand(25, wanderM = 6.0) }
        screen.waitUntil("the stop", 60_000) { LocationHub.state.value?.let { it.speedMps == 0.0 && it.match != null && it.match!!.doneM > BEND_M - 30 } == true }
        pause(4_000) // the last leg of the movement and the zoom
        val first = rotation(); var most = 0.0
        repeat(60) { pause(200); most = maxOf(most, abs(angleDiff(first, rotation()))) }
        assertTrue("the map turned by $most°", most < 0.5)
    }

    @Test
    fun followingEndsBehindTheLastPoint() {
        ride { go(40.0, 1_000, untilM = stages[0].lengthMeters); stand(3) }
        pause(5_000)
        assertEquals("ended too early", KEY_1, repo.activeKey)
        // Offered already on the last 300 m, half a minute before the end
        screen.waitUntil("the end of following", 120_000) { repo.activeKey == null }
        screen.waitFor("Next: Stage 2")
        screen.press("Follow")
        screen.waitUntil("the next stage") { repo.activeKey == KEY_2 }
        assertTrue(!screen.shows("Next: Stage 2"))
    }

    // ---- the ride ----

    private class Fix(val atM: Double, val kmh: Double)

    private inner class Plan {
        val fixes = mutableListOf<Fix>()
        private var m = 0.0
        fun stand(seconds: Int, wanderM: Double = 0.0) = repeat(seconds) { fixes += Fix(m + if (it % 4 < 2) wanderM * (it % 2) else -wanderM * (it % 2), 0.0) }
        fun go(kmh: Double, seconds: Int, untilM: Double = Double.MAX_VALUE) {
            for (s in 0 until seconds) { if (m >= untilM) break; m = minOf(m + kmh / 3.6, untilM); fixes += Fix(m, kmh) }
        }
    }

    /** One position a second along the first stage. */
    private fun ride(plan: Plan.() -> Unit) {
        val fixes = Plan().apply(plan).fixes
        val track = stages[0]
        NavService.replay(context, object : FixSource {
            override fun start(scope: CoroutineScope, onFix: (GpsFix) -> Unit, onFinished: () -> Unit): Job = scope.launch {
                for (f in fixes) {
                    val p = track.poseAt(f.atM)
                    onFix(
                        GpsFix(
                            lat = p.lat, lon = p.lon, speedMps = f.kmh / 3.6, bearingDeg = if (f.kmh > 0) p.bearingDeg else null, accuracyM = 4.0,
                            timeMillis = System.currentTimeMillis(), simulated = true, receivedAtMs = SystemClock.elapsedRealtime(),
                        ),
                    )
                    delay(1_000)
                }
                // No onFinished: the emulator's own GPS is somewhere else
            }
        })
    }

    // ---- the map ----

    private fun mapView(v: View): MapView? = v as? MapView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { mapView(g.getChildAt(it)) } }
    private fun <T> onMap(read: (MapView) -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching { read(WindowInspector.getGlobalWindowViews().firstNotNullOf(::mapView)) } }
        return result!!.getOrThrow()
    }

    private fun zoom(): Double = onMap { it.model.mapViewPosition.zoom }
    private fun rotation(): Double = onMap { it.mapRotation.degrees.toDouble() }

    private fun restsAt(level: Int) {
        val seen = mutableListOf<Double>()
        screen.waitUntil("zoom $level", 30_000) { seen += zoom(); seen.size >= 5 && seen.takeLast(5).all { it == level.toDouble() } }
    }

    private fun pause(ms: Long) = SystemClock.sleep(ms)

    private companion object {
        const val KEY_1 = "Stages.gpx#0"
        const val KEY_2 = "Stages.gpx#1"
        /** 300 m north, then east: the bend. */
        const val BEND_M = 300.0
        private fun stage(name: String, points: List<Pair<Double, Double>>) =
            "<trk><name>$name</name><trkseg>" + points.joinToString("") { (lat, lon) -> """<trkpt lat="$lat" lon="$lon"/>""" } + "</trkseg></trk>"
        val STAGES = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">""" +
            stage("Stage 1", listOf(40.0 to -40.0, 40.0027 to -40.0, 40.0027 to -39.996)) +
            stage("Stage 2", listOf(40.0027 to -39.996, 40.0127 to -39.996)) + "</gpx>"
    }
}
