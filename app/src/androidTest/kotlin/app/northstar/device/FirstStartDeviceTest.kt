package app.northstar.device

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.MainActivity
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.StartZoom
import app.northstar.gpx.GpxRepository
import app.northstar.guide.Screen
import app.northstar.location.FixSource
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.screen.zoomKeys
import app.northstar.settings.ScreenOrientation
import app.northstar.settings.Settings
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mapsforge.map.android.view.MapView

/**
 * The first ride after installing: a map, no remembered zoom level, auto-zoom off (as from the factory). The map opens as an
 * overview and must not stay there once the position is known ([StartZoom]). Made-up place in the Atlantic.
 */
@RunWith(AndroidJUnit4::class)
class FirstStartDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val screen by lazy { Screen(instrumentation, File(context.cacheDir, "first")) }
    private lateinit var app: ActivityScenario<MainActivity>

    @Before
    fun open() {
        location(false) // the emulator's own GPS would deliver the first position by itself
        EmptyMap.write(File(context.getExternalFilesDir(null), "maps/Atlantic.map"), LAT - 0.1, LON - 0.1, LAT + 0.1, LON + 0.1)
        Settings(context).orientation = ScreenOrientation.LANDSCAPE
        app = ActivityScenario.launch(MainActivity::class.java)
        screen.waitFor("Settings", 30_000)
        screen.waitUntil("the overview", 30_000) { zoom() == StartZoom.OVERVIEW }
    }

    @After
    fun close() {
        NavService.stopSimulation(context)
        app.close()
        location(true)
    }

    @Test
    fun firstPositionBringsTheMapCloser() {
        SystemClock.sleep(17_000) // the place is saved every 15 s
        assertNull("the overview was remembered", Settings(context).lastPosition())
        stand()
        restsAt(StartZoom.RIDING)
        SystemClock.sleep(17_000)
        assertEquals(StartZoom.RIDING, Settings(context).lastPosition()?.third)
        // From now on every level is the rider's own, also the overview's
        repeat(StartZoom.RIDING - StartZoom.OVERVIEW) { zoomKeys.tryEmit(-1); SystemClock.sleep(600) }
        restsAt(StartZoom.OVERVIEW)
        app.recreate()
        screen.waitFor("Settings", 30_000)
        restsAt(StartZoom.OVERVIEW)
    }

    @Test
    fun levelChosenBeforeStays() {
        repeat(2) { zoomKeys.tryEmit(+1); SystemClock.sleep(600) }
        stand()
        restsAt(StartZoom.OVERVIEW + 2)
    }

    /** As on the Nor7: the track is loaded (the map shows all of it), then followed. */
    @Test
    fun trackShownBeforeTheFirstPosition() {
        val entry = GpxRepository(context).importFile(File(context.cacheDir, "First.gpx").apply { writeText(TRACK) })
        app.recreate()
        screen.waitFor("Settings", 30_000)
        screen.waitUntil("the overview", 30_000) { zoom() == StartZoom.OVERVIEW }
        screen.press("GPX")
        screen.press(entry.title)
        screen.waitFor("Back to my position", 15_000)
        zoomKeys.tryEmit(+1); SystemClock.sleep(600) // a closer look at it is not the level to ride with
        stand()
        screen.waitUntil("the position", 15_000) { LocationHub.state.value != null }
        screen.press("Back to my position")
        restsAt(StartZoom.RIDING)
    }

    private fun location(on: Boolean) {
        val out = instrumentation.uiAutomation.executeShellCommand("cmd location set-location-enabled $on")
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() } // until it is done
    }

    /** One position a second at the same place. */
    private fun stand() = NavService.replay(context, object : FixSource {
        override fun start(scope: CoroutineScope, onFix: (GpsFix) -> Unit, onFinished: () -> Unit): Job = scope.launch {
            while (true) {
                onFix(
                    GpsFix(
                        lat = LAT, lon = LON, speedMps = 0.0, bearingDeg = null, accuracyM = 4.0,
                        timeMillis = System.currentTimeMillis(), simulated = true, receivedAtMs = SystemClock.elapsedRealtime(),
                    ),
                )
                delay(1_000)
            }
        }
    })

    private fun mapView(v: View): MapView? = v as? MapView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { mapView(g.getChildAt(it)) } }

    /** -1 while there is no map on the screen. */
    private fun zoom(): Int {
        var level = -1
        instrumentation.runOnMainSync {
            WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::mapView)?.let { level = it.model.mapViewPosition.zoomLevel.toInt() }
        }
        return level
    }

    private fun restsAt(level: Int) {
        val seen = mutableListOf<Int>()
        screen.waitUntil("zoom $level", 30_000) { seen += zoom(); seen.size >= 8 && seen.takeLast(8).all { it == level } }
    }

    private companion object {
        const val LAT = 40.0
        const val LON = -40.0
        const val TRACK = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>First</name><trkseg>""" +
            """<trkpt lat="40.0" lon="-40.0"/><trkpt lat="40.05" lon="-40.0"/><trkpt lat="40.05" lon="-39.95"/></trkseg></trk></gpx>"""
    }
}
