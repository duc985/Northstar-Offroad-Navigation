package app.northstar.device

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.MainActivity
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.search.NamedPlace
import app.northstar.guide.DemoRide
import app.northstar.location.LocationHub
import app.northstar.module.RouteProvider
import app.northstar.core.route.RoutingException
import app.northstar.routing.RouteNavigator
import app.northstar.search.Destination
import app.northstar.core.remote.RemoteKeys
import app.northstar.modules.Modules
import app.northstar.remote.RemoteModule
import app.northstar.settings.ScreenOrientation
import app.northstar.settings.Settings
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import app.northstar.gpx.GpxRepository
import app.northstar.core.units
import kotlin.math.roundToInt
import app.northstar.core.remote.WheelKey
import app.northstar.ui.SettingsCategory
import app.northstar.ui.lastSettingsCategory
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The handlebar remote's yellow frame on a 7" landscape screen, driven by the broadcasts of DMD's cable service: which
 * button is framed after each push of the joystick, on both dashboards, in the settings and in dialogs.
 */
@RunWith(AndroidJUnit4::class)
class RemoteFrameDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var app: ActivityScenario<MainActivity>

    @Before
    fun open() {
        // Just under 600 dp: from there on Android has a taskbar, which sometimes stayed over the bottom of the app.
        // Already set by device-tests.sh, once for all tests, because the taskbar is made anew at every change
        shell("wm size 800x1280"); shell("wm density 216")
        shell("settings put secure immersive_mode_confirmations confirmed") // Android's "Viewing full screen" would take the keys
        shell("wm set-ignore-orientation-request false")
        Settings(context).apply { orientation = ScreenOrientation.LANDSCAPE; dashboard = true; appsDashboard = true; wunderLinqData = true } // engine data: only with them the engine light and the rev bar are there
        instrumentation.runOnMainSync { Modules.setEnabled(Modules.all.first { it.id == "remote" }, true) }
        lastSettingsCategory = SettingsCategory.DASHBOARD // stays while the app runs, from one test to the next
        app = ActivityScenario.launch(MainActivity::class.java)
        waitUntil("the dashboard") { shown("Exit") }
        // On a new device the menu can open by itself (no maps yet): start from the dashboard
        repeat(3) { if (shown("Back")) { shell("input keyevent 4"); pause(800) } }
        pause(1_000) // the remote is listened to once the map screen has settled
    }

    /** Off at the end: a test that stops halfway would leave the remote's menu mode on for the next one. */
    @After
    fun close() { onMain { RemoteModule.setWheel(false); Modules.setEnabled(RemoteModule, false) }; app.close() }

    @Test
    fun dashboardOneStepPerPush() {
        assertEquals(null, framed())
        push(RIGHT); assertFramed("GPX")                    // the first push only shows the frame
        push(RIGHT); assertFramed("SOS")
        // Held for 2 s: one step
        down(RIGHT); pause(2_000); up(RIGHT); assertFramed("Apps")
        // Rolled from right to down and up without the middle: one step
        down(RIGHT); down(DOWN); up(RIGHT); down(LEFT); up(DOWN); up(LEFT); assertFramed("Settings")
        push(RIGHT); push(RIGHT); assertFramed("Exit")      // stops at the edge
        push(UP); assertFramed("Filled up")
        push(LEFT); push(RIGHT); assertFramed("Filled up")       // the engine lamp and back
        push(UP); assertTrue(framed().orEmpty(), framed().orEmpty().contains("Trip"))
        push(B); assertEquals(null, framed())
    }

    @Test
    fun frameGoesAwayByItself() {
        push(RIGHT); assertFramed("GPX")
        pause(11_000)
        assertEquals(null, framed())
        push(LEFT); assertFramed("GPX")
    }

    /** Menu mode belongs to the remote: the screen made anew (Exit and back, a new map) is still in it, the frame stays. */
    @Test
    fun menuModeOutlastsTheScreen() {
        down(A); pause(1_200); up(A); waitUntil("the frame") { framed() != null }
        restart()
        push(RIGHT); waitUntil("the frame on the new screen") { framed() != null }
        pause(11_000)
        assertNotEquals("gone as without menu mode", null, framed())
        down(A); pause(1_200); up(A); waitUntil("the frame is gone") { framed() == null }
    }

    @Test
    fun touchTakesTheFrameAway() {
        push(RIGHT); assertFramed("GPX")
        shell("input tap 640 200") // the speed, not a button
        waitUntil("the frame is gone") { framed() == null }
        push(RIGHT); assertFramed("GPX")
    }

    /** The same over Bluetooth: the remote is a keyboard. */
    @Test
    fun bluetoothKeys() {
        push(RIGHT); assertFramed("GPX")
        shell("input keyevent $RIGHT"); assertFramed("SOS")
        pause(300)
        shell("input keyevent $RIGHT"); assertFramed("Apps")
        shell("input keyevent $B"); waitUntil("the frame is gone") { framed() == null }
    }

    @Test
    fun resetKeepsTheFrame() {
        push(RIGHT); repeat(4) { push(RIGHT) }; push(UP); assertFramed("Filled up")
        push(A); assertFramed("Cancel")
        push(A); assertFramed("Filled up")
    }

    /** A marks the trip under the frame, the button is then for the trip and asks nothing. */
    @Test
    fun resetAMarkedTrip() {
        push(RIGHT); repeat(4) { push(RIGHT) }; push(UP); assertFramed("Filled up")
        push(UP); val trip = framed().orEmpty(); assertTrue(trip, trip.contains("Trip"))
        push(A); waitUntil("the trip on the button") { shown("Reset Trip 1") || shown("Reset Trip 2") }
        assertTrue("the frame stays on the trip", framed().orEmpty().contains("Trip"))
        push(DOWN); assertTrue(framed().orEmpty(), framed().orEmpty().startsWith("Reset Trip"))
        push(A); assertFramed("Filled up"); assertTrue("no question", !shown("Cancel"))
    }

    @Test
    fun exitAsksFirst() {
        push(RIGHT); repeat(4) { push(RIGHT) }; assertFramed("Exit")
        push(A)
        waitUntil("the question") { shown("Exit Northstar?") }
        pause(1_000) // the question's window takes the keys a moment after it is drawn
        push(RIGHT); push(DOWN)
        assertTrue(framed().orEmpty(), framed() in listOf("Close", "Cancel", "Exit"))
        push(B)
        waitUntil("the question is closed") { !shown("Exit Northstar?") }
        assertTrue(shown("Settings"))
    }

    @Test
    fun appsDashboard() {
        push(RIGHT); push(LEFT); push(LEFT); assertFramed("Home")
        push(A)
        waitUntil("the apps dashboard") { shown("Choose widget") }
        assertFramed("Home")
        push(UP); assertFramed("Add app")
        push(RIGHT); assertFramed("Choose widget")
        push(LEFT); assertFramed("Add app")
        push(DOWN); push(DOWN)
        assertTrue(framed().orEmpty(), framed() in listOf("Home", "Map", "GPX", "SOS", "Apps", "Settings", "Exit"))
    }

    @Test
    fun settingsAndTheirDialogs() {
        push(RIGHT); repeat(3) { push(RIGHT) }; assertFramed("Settings")
        push(A)
        waitUntil("the settings") { shown("Dashboard & screen") }
        pause(800)
        assertNotEquals("the frame moves into the menu", null, framed())
        // Down the rail; the dashboard behind never gets the frame
        val seen = (1..25).map { push(DOWN); framed() }
        assertTrue("$seen", seen.none { it == null || it == "Filled up" || it == "GPX" || it == "Exit" })
        push(RIGHT)
        val before = framed()
        push(ROCKER_UP)
        assertNotEquals("the rocker pages through the list", before, framed())
        push(B)
        waitUntil("the dashboard again") { !shown("Dashboard & screen") }
    }

    /** Whatever the frame stops at has to show it: Material's own buttons don't by themselves. */
    @Test
    fun everySettingsPageShowsTheFrame() {
        push(RIGHT); repeat(3) { push(RIGHT) }; push(A)
        waitUntil("the settings") { shown("Dashboard & screen") }
        pause(800)
        val unseen = mutableListOf<String>()
        for (c in SettingsCategory.entries) {
            onMain { click(c.title) }; pause(500)
            for (i in 1..12) { push(if (i == 1) RIGHT else DOWN); if (!drawn()) unseen += "${c.title}: ${framed()} ($missed)".also { if (unseen.isEmpty()) unseen += "On the screen: ${systemWindows()}" } }
        }
        assertEquals("focused, but no frame to see", emptyList<String>(), unseen.distinct())
        // A tile with a gear inside
        onMain { click("Map") }; pause(500); push(RIGHT)
        reach(DOWN, "the tile's row", 30) { it.startsWith("High contrast") }
        push(RIGHT); assertTrue("the tile: ${framed()}", framed().orEmpty().startsWith("Map POIs"))
        push(RIGHT); assertFramed("Map POI categories")
        push(LEFT); assertTrue("back on the tile: ${framed()}", framed().orEmpty().startsWith("Map POIs"))
    }

    @Test
    fun gpxPageShowsTheFrame() {
        importTrack().activeKey = "Test track.gpx#0"
        restart()
        push(RIGHT); push(A)
        waitUntil("the track") { shown("Following") }
        pause(800)
        // Into the row and through all its buttons, only with the joystick
        reach(DOWN, "the track's row") { it.contains("Test track") && !it.contains("1 POI") }
        assertTrue("no frame to see on the row", drawn())
        val buttons = mutableListOf<String?>()
        do { push(RIGHT); buttons += framed(); assertTrue("focused, but no frame to see: ${framed()}", drawn()) } while (framed() != FOLLOWING && buttons.size < 10)
        assertTrue("$buttons", buttons.containsAll(listOf("Delete file", "Track info", FOLLOWING)))
        push(RIGHT); assertFramed(FOLLOWING) // the row ends here
        push(A); waitUntil("the choice") { shown("Reverse direction") && shown("Stop following") }
        pause(800); push(B); waitUntil("the choice is closed") { !shown("Stop following") }
        pause(500)
        reach(LEFT, "the bin") { it == "Delete file" }
        // The question takes the frame along, first to the answer that keeps the file, and gives it back
        push(A); assertFramed("Cancel")
        push(A); assertFramed("Delete file"); assertTrue("the file is still there", shown("Following"))
        // B is "no" too: it closes the question, not the page
        push(A); assertFramed("Cancel")
        push(B); assertFramed("Delete file"); assertTrue("the page is still open", shown("Following")); assertTrue("the question is closed", !shown("Cancel"))
        push(LEFT); assertTrue("back on the row: ${framed()}", framed().orEmpty().contains("Test track"))
        // The POIs of the file: open the list, then a POI's own buttons
        reach(DOWN, "the POIs' row") { it.contains("1 POI") }
        reach(RIGHT, "the arrow") { it == "List the POIs" }
        push(A); waitUntil("the POI") { shown("Edit POI") }
        reach(DOWN, "the POI's row") { it.contains("Test point") && !it.contains("1 POI") }
        reach(RIGHT, "the pencil") { it == "Edit POI" }
        reach(RIGHT, "the bin") { it == "Delete POI" }
    }

    /** A track not followed yet: "Start" in its row. */
    @Test
    fun startsATrack() {
        importTrack().activeKey = null
        restart()
        push(RIGHT); push(A)
        waitUntil("the track") { shown("Test track") }
        pause(800)
        reach(DOWN, "the track's row") { it.contains("Test track") && !it.contains("1 POI") }
        reach(RIGHT, "Start") { it == "Start" }
        push(A)
        waitUntil("the start dialog") { shown("Start: Test track") }
    }

    /** A way to the track chosen with A: the frame goes on to the button that starts it, A again starts. */
    @Test
    fun startsATrackFromAfar() {
        importTrack().activeKey = null
        shell("appops set ${context.packageName} android:mock_location allow")
        val gps = DemoRide(context).apply { ride((0..50).map { TrackPoint(40.05 + it * 0.001, -40.0) }, 300.0) }
        val thread = gps.start()
        try {
            restart()
            waitUntil("a position") { LocationHub.state.value != null }
            push(RIGHT); push(A)
            waitUntil("the track") { shown("Test track") }
            pause(800)
            reach(DOWN, "the track's row") { it.contains("Test track") && !it.contains("1 POI") }
            reach(RIGHT, "Start") { it == "Start" }
            push(A)
            waitUntil("the start dialog") { shown("Navigate to the start") }
            pause(1_000) // the window takes the keys a moment after it is drawn
            push(DOWN); reach(DOWN, "a way") { "Navigate to" in it || "Follow without" in it }
            reach(LEFT, "the start") { "Navigate to the start" in it }
            reach(RIGHT, "the nearest point") { "Navigate to the nearest point" in it }
            push(A); assertFramed("Offline")
            reach(UP, "the ways again") { "Navigate to" in it || "Follow without" in it }
            reach(RIGHT, "no navigation") { "Follow without navigation" in it }
            push(A); assertFramed("Follow track now")
            push(A)
            waitUntil("the track is followed") { GpxRepository(context).activeKey != null && !shown("Follow track now") }
        } finally {
            GpxRepository(context).activeKey = null // the next tests expect the dashboards without a track
            gps.stop(); thread.join(3_000)
        }
    }

    /** On the way "End" in the trip box stands for the destination's card; its question answered with the remote, then the card and its cross. */
    @Test
    fun destinationCard() {
        shell("appops set ${context.packageName} android:mock_location allow")
        val line = (0..50).map { TrackPoint(40.0 + it * 0.001, -40.0) }
        val gps = DemoRide(context).apply { ride(line, 300.0) }
        val thread = gps.start()
        try {
            val goal = NamedPlace("Somewhere", "Map point", line.last().lat, line.last().lon)
            waitUntil("a position") { LocationHub.state.value != null }
            instrumentation.runOnMainSync { Destination.set(goal); RouteNavigator.start(Router(line), goal) }
            waitUntil("the route") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
            pause(1_500)
            push(RIGHT); push(LEFT); assertFramed("Map")
            assertTrue("the trip box is instead of the card", !shown("Remove destination"))
            reach(UP, "the trip box") { it in setOf("Save this place", "End", "Route options") }
            reach(LEFT, "End") { it == "End" }
            push(A); waitUntil("the question") { shown("End now") }
            pause(1_000) // the question's window takes the keys a moment after it is drawn
            push(DOWN); push(DOWN); reach(RIGHT, "End now") { it == "End now" }
            push(A); waitUntil("the navigation has ended") { RouteNavigator.active.value == null }
            waitUntil("its card is gone too") { !shown("Somewhere") }
            // Chosen again, without a route: its cross
            instrumentation.runOnMainSync { Destination.set(goal) }
            waitUntil("the card") { shown("Somewhere") }
            pause(500)
            reach(UP, "the destination again") { it.contains("Somewhere") }
            push(RIGHT); assertFramed("Remove destination"); assertTrue("no frame to see", drawn())
            push(LEFT); assertTrue("back on the card: ${framed()}", framed().orEmpty().contains("Somewhere"))
            push(RIGHT); push(A)
            waitUntil("no destination") { !shown("Remove destination") }
        } finally {
            instrumentation.runOnMainSync { RouteNavigator.stop(); Destination.set(null) }
            gps.stop(); thread.join(3_000)
        }
    }

    /** The panel below the destination while routing files are missing: every button of it, down with the joystick and back up to the card. */
    @Test
    fun missingRoutingFiles() {
        shell("appops set ${context.packageName} android:mock_location allow")
        val line = (0..50).map { TrackPoint(40.0 + it * 0.001, -40.0) }
        val gps = DemoRide(context).apply { ride(line, 300.0) }
        val thread = gps.start()
        try {
            val goal = NamedPlace("Somewhere with a long name, far out in the Atlantic Ocean", "Map point", line.last().lat, line.last().lon)
            waitUntil("a position") { LocationHub.state.value != null }
            instrumentation.runOnMainSync { Destination.set(goal); RouteNavigator.start(Router(line, missing = listOf("W40_N40")), goal) }
            waitUntil("the missing files") { shown("Download routing files") }
            pause(1_500)
            push(RIGHT); push(LEFT); assertFramed("Map")
            reach(UP, "the destination") { it.contains("Somewhere") }
            push(A); pause(500) // opens the panel again, should its 20 s be over
            val seen = mutableListOf<String>()
            repeat(5) { push(DOWN); seen += framed().toString(); assertTrue("focused, but no frame to see: ${framed()}", drawn()) }
            for (button in listOf("Download routing files", "Not now", "Online")) {
                if (onMain { nodes().any { n -> words(n).any { it == button } } }) assertTrue("$button not reached: $seen", seen.any { button in it })
            }
            assertTrue("$seen", "Download routing files" in seen)
        } finally {
            instrumentation.runOnMainSync { RouteNavigator.stop(); Destination.set(null) }
            gps.stop(); thread.join(3_000)
        }
    }

    /** Map moved away on the dashboard: the frame goes from card to card and passes the crosshair by, A without a frame opens its menu. */
    @Test
    fun crosshairIsPassedBy() {
        shell("appops set ${context.packageName} android:mock_location allow")
        val line = (0..50).map { TrackPoint(40.0 + it * 0.001, -40.0) }
        val gps = DemoRide(context).apply { ride(line, 300.0) }
        val thread = gps.start()
        try {
            // Riding, the map would go back to the position after 30 s: on a slow emulator in the middle of the test
            Settings(context).crosshairSeconds = 0; restart()
            waitUntil("a position") { LocationHub.state.value != null }
            instrumentation.runOnMainSync { Destination.set(NamedPlace("Somewhere", "Map point", line.last().lat, line.last().lon)) }
            waitUntil("the destination") { shown("Remove destination") }
            pause(1_000)
            push(RIGHT); push(LEFT); assertFramed("Map")
            reach(UP, "the destination") { it.contains("Somewhere") }
            push(A); waitUntil("the map shows it") { shown("Back to my position") && shown("Menu for this point") }
            pause(500)
            val seen = mutableListOf<String?>()
            for (key in listOf(DOWN, DOWN, DOWN, DOWN, DOWN, UP, UP, UP, UP, UP, RIGHT, LEFT, DOWN, RIGHT, LEFT, UP)) {
                push(key); seen += framed(); assertTrue("focused, but no frame to see: ${framed()}", drawn())
            }
            assertTrue("$seen", seen.none { it == null || "Menu for this point" in it })
            assertTrue("the way back is reached: $seen", seen.any { "Back to my position" in it.orEmpty() })
            push(B); waitUntil("the frame is gone") { framed() == null }
            assertTrue("the crosshair is still there", shown("Menu for this point"))
            push(A); waitUntil("the point menu") { shown("Navigate here") }
        } finally {
            instrumentation.runOnMainSync { Destination.set(null) }
            Settings(context).crosshairSeconds = 10
            gps.stop(); thread.join(3_000)
        }
    }

    /** While testing the buttons they only appear in the monitor, and its lines stay on the screen. */
    @Test
    fun keyMonitor() {
        lastSettingsCategory = SettingsCategory.REMOTE
        push(RIGHT); repeat(3) { push(RIGHT) }; push(A)
        waitUntil("the monitor") { shown("Test the buttons") }
        pause(800)
        push(RIGHT)
        reach(DOWN, "the test button", 25) { it == "Test the buttons" }
        push(A); waitUntil("the test") { shown("Stop the test") }
        for (k in listOf(UP, LEFT, UP, DOWN, B, A)) push(k)
        assertTrue("still on the page and testing", shown("Stop the test"))
        val top = onMain { nodes().filter { n -> words(n).any { it.contains("key_press=$A") } }.minOf { it.boundsInRoot.height } }
        assertTrue("the newest line is on the screen", top > 0)
        waitUntil("the end by itself") { shown("Test the buttons") }
        push(B)
        waitUntil("the dashboard again") { !shown("Test the buttons") }
    }

    /** Portrait: the frame starts at "Home", every A goes on to the next page and the frame stays there. */
    @Test
    fun portrait() {
        upright()
        push(RIGHT); assertFramed("Home")
        push(A); waitUntil("the fuel page") { shown("Filled up") && shown("Trip 1") }
        assertFramed("Home")
        push(UP); assertFramed("Filled up"); assertTrue("no frame to see", drawn())
        push(A); assertFramed("Cancel")
        push(A); assertFramed("Filled up")
        push(UP); assertTrue(framed().orEmpty(), framed().orEmpty().contains("Trip"))
        downToHome()
        push(A); waitUntil("the apps page") { shown("Choose widget") }
        push(UP); assertFramed("Add app")
        downToHome()
        push(A); waitUntil("the riding page") { !shown("Choose widget") && !shown("Filled up") }
        // The engine lamp is there on every page
        reach(UP, "the engine lamp") { "engine fault" in it }
        push(B); assertEquals(null, framed())
        // The whole map: there the joystick moves the map, menu mode (A held) brings the frame back
        push(RIGHT); push(RIGHT); assertFramed("Map")
        push(A); waitUntil("the whole map") { !shown("No engine fault") }
        push(RIGHT); waitUntil("the crosshair") { shown("Menu for this point") }
        onMain { click("Home") }
        waitUntil("the riding page again") { shown("No engine fault") }
    }

    /** The menu in portrait is a window of its own. */
    @Test
    fun portraitMenu() {
        upright()
        onMain { click("Settings") }
        waitUntil("the settings") { shown("Dashboard & screen") }
        pause(1_000)
        push(DOWN); push(RIGHT); push(DOWN)
        assertNotEquals("the frame moves in the menu", null, framed()); assertTrue("no frame to see on ${framed()}", drawn())
        push(B)
        waitUntil("the dashboard again") { !shown("Dashboard & screen") }
    }

    /** Phone in portrait: fewer buttons, the whole map has its button on the map, and the frame gets there. */
    @Test
    fun portraitPhone() {
        shell("wm size 1080x2400"); shell("wm density 420")
        try {
            upright()
            assertTrue("no room for Map and Apps", !shown("Map") && !shown("Apps"))
            push(RIGHT); assertFramed("Home")
            reach(UP, "the whole map") { it == "Whole map" }
            push(A); waitUntil("the whole map") { !shown("No engine fault") }
            push(LEFT); waitUntil("the crosshair") { shown("Menu for this point") }
            onMain { click("Home") }
            waitUntil("the riding page again") { shown("No engine fault") }
        } finally {
            shell("wm size 800x1280"); shell("wm density 216")
        }
    }

    /** Too low for the dashboard in portrait: the map with its button bar, the joystick moves the map. */
    @Test
    fun portraitWithoutRoom() {
        shell("wm density 320")
        try {
            upright(home = false)
            assertTrue("no pages", !shown("Home") && !shown("No engine fault"))
            push(RIGHT)
            waitUntil("the crosshair") { shown("Menu for this point") }
        } finally {
            shell("wm density 216")
        }
    }

    /** The small overview map belongs to the whole map, a dashboard has no room for it. */
    @Test
    fun overviewOnTheWholeMapOnly() {
        Settings(context).overviewMap = true
        try {
            restart(); pause(2_000)
            assertEquals("maps on the dashboard", 1, maps())
            onMain { click("Map") }; waitUntil("the overview") { maps() == 2 }
            onMain { click("Back to dashboard") }; waitUntil("the dashboard without it") { maps() == 1 }
            onMain { click("Map") }; waitUntil("the overview again") { maps() == 2 }
        } finally {
            Settings(context).overviewMap = false
        }
    }

    private fun maps(): Int = onMain {
        fun count(v: View): Int = if (!v.isShown) 0 else if (v is org.mapsforge.map.android.view.MapView) 1 else (v as? ViewGroup)?.let { g -> (0 until g.childCount).sumOf { count(g.getChildAt(it)) } } ?: 0
        WindowInspector.getGlobalWindowViews().sumOf(::count)
    }

    /** Turned while a page is open: it is still there, or the riding dashboard where fuel has no page of its own. */
    @Test
    fun turningKeepsThePage() {
        upright()
        onMain { click("Home") }; waitUntil("the fuel page") { shown("Trip 1") }
        turn(ScreenOrientation.LANDSCAPE); waitUntil("the riding dashboard") { shown("Track end") || shown("r/min") }
        onMain { click("Home") }; waitUntil("the apps dashboard") { shown("Choose widget") }
        turn(ScreenOrientation.PORTRAIT); waitUntil("the apps page") { shown("Choose widget") && shown("No engine fault") }
        // The whole map stays the whole map, and "Home" leads back in both
        onMain { click("Map") }; waitUntil("the whole map") { !shown("No engine fault") }
        turn(ScreenOrientation.LANDSCAPE); waitUntil("the map alone") { !shown("Exit") }
        turn(ScreenOrientation.PORTRAIT); waitUntil("the bar") { shown("Exit") }
        onMain { click("Home") }; waitUntil("the apps page again") { shown("Choose widget") }
    }

    private fun turn(to: ScreenOrientation) {
        app.onActivity { it.requestedOrientation = to.android(false) }
        pause(3_000)
    }

    private fun upright(home: Boolean = true) {
        app.close()
        Settings(context).orientation = ScreenOrientation.PORTRAIT
        app = ActivityScenario.launch(MainActivity::class.java)
        waitUntil("the main screen") { shown("Settings") && shown("Home") == home }
        repeat(3) { if (shown("Back")) { shell("input keyevent 4"); pause(800) } }
        pause(1_000)
    }

    @Test
    fun mapAloneStillMovesWithTheJoystick() {
        push(RIGHT); push(LEFT); assertFramed("Map")
        push(A)
        waitUntil("the map alone") { !shown("Exit") }
        push(RIGHT)
        waitUntil("the crosshair") { shown("Menu for this point") }
    }

    /** The map alone, A held: the frame is on the trip box's pin and walks on, also after it was used on the dashboard before. */
    @Test
    fun menuModeOnTheMapAlone() {
        shell("appops set ${context.packageName} android:mock_location allow")
        val line = (0..50).map { TrackPoint(40.0 + it * 0.001, -40.0) }
        val gps = DemoRide(context).apply { ride(line, 300.0) }
        val thread = gps.start()
        try {
            val goal = NamedPlace("Somewhere", "Map point", line.last().lat, line.last().lon)
            waitUntil("a position") { LocationHub.state.value != null }
            instrumentation.runOnMainSync { Destination.set(goal); RouteNavigator.start(Router(line), goal) }
            waitUntil("the route") { RouteNavigator.active.value != null && RouteNavigator.busy.value == null }
            pause(1_500)
            push(RIGHT); push(LEFT); assertFramed("Map")
            push(B); waitUntil("the frame is gone") { framed() == null }
            onMain { click("Map") }; waitUntil("the map alone") { !shown("Exit") }
            pause(1_000)
            down(A); pause(1_200); up(A); assertFramed("Save this place"); assertTrue("no frame to see", drawn())
            push(RIGHT); assertFramed("End")
            push(A); waitUntil("the question") { shown("End now") }
            pause(500); push(B); waitUntil("the question is closed") { !shown("End now") }
            // The three dots: down through the options, and on to the window of "Road blocked"
            pause(500); push(RIGHT); assertFramed("Route options")
            push(A); waitUntil("the options") { shown("Toll roads") }
            pause(1_000)
            reach(DOWN, "the profiles") { it == "Road" || it.startsWith("Offroad") } // one row: the nearest one below
            reach(RIGHT, "Offroad hard") { it == "Offroad hard" }
            push(A); waitUntil("the profile") { RouteNavigator.profile.value == RouteProfile.OFFROAD_HARD }
            // Side by side: what to prefer is below the last profile, what to avoid left of it
            reach(DOWN, "what to prefer") { it.contains("Curvy roads") }
            push(A); waitUntil("curvy roads") { RouteNavigator.avoid.value.curvy }
            reach(LEFT, "what to avoid") { it.contains("Bad ways") || it.contains("Toll roads") || it.contains("Motorways") }
            reach(DOWN, "Update route") { it == "Update route" }
            // Side by side: up leads to one of the two, depending on the button below
            reach(UP, "the other ways") { it.startsWith("Road blocked") || it.startsWith("Other route") }
            push(RIGHT); assertTrue(framed().orEmpty(), framed().orEmpty().startsWith("Other route"))
            push(LEFT); assertTrue(framed().orEmpty(), framed().orEmpty().startsWith("Road blocked"))
            push(A); waitUntil("the way round") { shown("Keep route") }
            pause(1_000)
            reach(DOWN, "Keep route") { it == "Keep route" }
            push(A); waitUntil("the window is closed") { !shown("Keep route") }
            down(A); pause(1_200); up(A); waitUntil("the frame is gone") { framed() == null }
        } finally {
            instrumentation.runOnMainSync { RouteNavigator.setProfile(RouteProfile.ROAD); RouteNavigator.setAvoid(RouteAvoid.NONE); RouteNavigator.stop(); Destination.set(null) }
            gps.stop(); thread.join(3_000)
        }
    }

    /** A made-up track in the Atlantic with one POI. */
    private fun importTrack() = GpxRepository(context).also { repo ->
        if (repo.loadAll().isEmpty()) repo.importFile(File(context.cacheDir, "Test track.gpx").apply { writeText(TRACK) })
    }

    private fun restart() {
        app.close()
        app = ActivityScenario.launch(MainActivity::class.java)
        waitUntil("the dashboard") { shown("Exit") }
        pause(1_000)
    }

    private class Router(private val line: List<TrackPoint>, private val missing: List<String> = emptyList()) : RouteProvider {
        override val label = "Offline"
        override val online = false
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            if (missing.isNotEmpty()) throw RoutingException("files missing", missingFiles = missing)
            return Route(line, emptyList())
        }
    }

    // ---- the BMW Wonder Wheel through a WunderLINQ: a Bluetooth keyboard, so its keys come over "input" ----

    /** On the dashboard: turning zooms, after a push to the left it goes from button to button, also turned quickly. */
    @Test
    fun wheelOnTheDashboard() {
        wheelOn()
        val zoom = startZoom()
        keys(DOWN, DOWN); waitZoom(zoom - 2)
        keys(UP, UP, UP); waitZoom(zoom + 1)
        assertEquals("turning shows no frame", null, framed())
        // After a touch the first click counts too, and only for the zoom: Android would lose it and frame a button
        shell("input tap 3 3"); pause(800)
        keys(DOWN); waitZoom(zoom)
        assertEquals("still no frame", null, framed())
        keys(UP); waitZoom(zoom + 1)
        keys(LEFT); assertFramed("GPX")
        keys(DOWN, DOWN, DOWN); assertFramed("Settings") // one shell command: the keys come right after each other
        keys(UP); assertFramed("Apps")
        assertEquals("the map stays", zoom + 1, mapZoom())
        keys(LEFT); waitUntil("the frame is gone") { framed() == null }
        keys(LEFT); keys(DOWN, DOWN, DOWN); assertFramed("Settings")
        keys(RIGHT); waitUntil("the settings") { shown("Dashboard & screen") }
        pause(800)
        keys(DOWN, DOWN); assertNotEquals(null, framed())
        keys(LEFT); waitUntil("the dashboard again") { !shown("Dashboard & screen") }
    }

    /** One remote at a time: with the wheel the DMD cable does nothing, without it the cable works as before. */
    @Test
    fun wheelSwitchesTheCableOff() {
        wheelOn()
        val zoom = startZoom()
        push(ROCKER_UP); push(RIGHT); pause(500)
        assertEquals(zoom, mapZoom()); assertEquals(null, framed())
        onMain { RemoteModule.setWheel(false) }
        push(ROCKER_UP); waitZoom(zoom + 1)
        push(RIGHT); assertFramed("GPX")
    }

    /** Upright on a phone: the frame on the pages, a question, and on the map alone, where it goes away by itself. */
    @Test
    fun wheelUprightOnAPhone() {
        shell("wm size 1080x2400"); shell("wm density 420")
        upright()
        wheelOn()
        val zoom = startZoom()
        keys(DOWN); waitZoom(zoom - 1)
        keys(LEFT); assertNotEquals("a frame on the page", null, waitFramed())
        turnTo("Exit"); keys(A)
        waitUntil("the question") { shown("Exit Northstar?") }
        pause(1_000)
        keys(B); waitUntil("the question is closed") { !shown("Exit Northstar?") }
        turnTo("Whole map"); keys(RIGHT); waitUntil("the whole map") { !shown("No engine fault") }
        keys(LEFT); assertNotEquals("a frame on the map", null, waitFramed())
        pause(11_500); assertEquals("gone by itself", null, framed())
        keys(UP); waitZoom(zoom)
    }

    /** The key monitor in the settings of an upright phone, a window of its own: every movement of the wheel arrives there and does nothing else. */
    @Test
    fun wheelKeyMonitorOnAPhone() {
        shell("wm size 1080x2400"); shell("wm density 420")
        lastSettingsCategory = SettingsCategory.REMOTE
        upright()
        wheelOn()
        onMain { click("Settings") }
        waitUntil("the key monitor") { shown("Test the buttons") }
        pause(1_000)
        onMain { click("Test the buttons") }
        waitUntil("the test") { shown("Stop the test") }
        keys(UP); keys(DOWN); keys(LEFT); keys(RIGHT); keys(66); keys(111)
        val lines = onMain { RemoteModule.monitor.value.map { it.second } }
        for (k in WheelKey.entries) assertTrue("$k missing: $lines", lines.any { it.endsWith("→ $k") })
        assertTrue("the page is gone", shown("Stop the test"))
    }

    /** Engine values and range as the WunderLINQ app sends them, and away again when it falls silent. */
    @Test
    fun wunderLinqValues() {
        onMain { Settings(context).useWunderLinq(true) }
        restart()
        fun send() = context.sendBroadcast(
            Intent("com.blackboxembedded.wunderlinq.ACTION_PERFORMANCE_DATA_AVAILABLE")
                .putExtra("rpm", 3456).putExtra("engineTemperature", 88.0).putExtra("voltage", 14.1).putExtra("fuelRange", 123.0),
        )
        try {
            waitUntil("the voltage") { send(); shown("14.1 V") }
            val range = "${units.fromKm(123.0).roundToInt()}" // miles on an American emulator
            waitUntil("the bike's range, $range") { send(); shown(range) && !shown("~ ") }
            waitUntil("the estimate again") { !shown("14.1 V") && shown("~ ") }
        } finally {
            onMain { Settings(context).useWunderLinq(false) }
        }
    }

    private fun wheelOn() = onMain { RemoteModule.setWheel(true) }

    private fun keys(vararg codes: Int) { shell("input keyevent ${codes.joinToString(" ")}"); pause(500) }

    private fun waitFramed(): String? { val end = SystemClock.elapsedRealtime() + 3_000; while (framed() == null && SystemClock.elapsedRealtime() < end) pause(100); return framed() }

    private fun turnTo(label: String) {
        val seen = mutableListOf(framed())
        while (seen.last() != label) { assertTrue("$label not reached: $seen", seen.size < 40); keys(DOWN); seen += framed() }
    }

    private fun mapZoom(): Int = onMap { it.model.mapViewPosition.zoomLevel.toInt() }

    private fun waitZoom(level: Int) {
        val end = SystemClock.elapsedRealtime() + 10_000
        while (mapZoom() != level && SystemClock.elapsedRealtime() < end) pause(100)
        val zoom = mapZoom()
        assertTrue("zoom $zoom instead of $level, framed ${framed()}, menu ${shown("Back")}, keys ${onMain { RemoteModule.monitor.value.map { it.second } }}", zoom == level)
    }

    /** Without a map and a position the map has no zoom level yet (0): the first step would go to the lowest one. */
    private fun startZoom(): Int = 12.also { z -> onMap { it.setZoomLevel(z.toByte()) }; pause(500) }

    private fun <T> onMap(use: (org.mapsforge.map.android.view.MapView) -> T): T = onMain {
        fun find(v: View): org.mapsforge.map.android.view.MapView? =
            v as? org.mapsforge.map.android.view.MapView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        use(WindowInspector.getGlobalWindowViews().firstNotNullOf(::find))
    }

    // ---- the remote ----

    /** Pushes the joystick until [there] is framed – the rider's way, step by step. */
    private fun reach(key: Int, what: String, max: Int = 10, there: (String) -> Boolean) {
        val seen = mutableListOf(framed())
        while (seen.last()?.let(there) != true) {
            assertTrue("$what not reached: $seen", seen.size <= max)
            push(key); seen += framed()
        }
    }

    /** Down into the button bar, where the frame lands on the button below, then left to "Home". */
    private fun downToHome() {
        val bar = setOf("Home", "Map", "GPX", "SOS", "Apps", "Settings", "Exit")
        reach(DOWN, "the button bar") { it in bar }
        reach(LEFT, "Home") { it == "Home" }
    }

    private fun send(extra: String, key: Int) = context.sendBroadcast(Intent("com.thorkracing.wireddevices.keypress").putExtra(extra, key))
    private fun down(key: Int) { send("key_press", key); pause(120) }
    private fun up(key: Int) { send("key_release", key); pause(400) }
    private fun push(key: Int) { down(key); up(key) }

    // ---- the screen ----

    private fun assertFramed(label: String) {
        val end = SystemClock.elapsedRealtime() + 3_000
        while (framed() != label && SystemClock.elapsedRealtime() < end) pause(100)
        assertEquals(label, framed())
    }

    /** What the framed button says, null = no frame. */
    private fun framed(): String? = onMain {
        val node = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true && it.config.getOrNull(SemanticsActions.OnClick) != null }
        node?.let { n -> words(n).ifEmpty { listOf("?") }.distinct().joinToString(" ") }.also { Log.i("RemoteFrameTest", "framed: $it") }
    }

    private fun click(label: String) = nodes().last { n -> label in words(n) && n.config.getOrNull(SemanticsActions.OnClick) != null }
        .config[SemanticsActions.OnClick].action!!.invoke()

    /** Where the last button without a frame was, for the message of a failed test. */
    private var missed = ""

    /** The framed button's whole place (not only its visible part), how far its page is scrolled, and the windows. */
    private fun surroundings(): String {
        val n = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }
        val scroll = generateSequence(n) { it.parent }.firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }
        val windows = WindowInspector.getGlobalWindowViews().filter { it.isShown }.map { v ->
            "${v.width}x${v.height} bars ${v.rootWindowInsets?.getInsets(WindowInsets.Type.systemBars())}"
        }
        return "whole ${n?.positionInRoot} ${n?.size}, scrolled ${scroll?.value?.invoke()} of ${scroll?.maxValue?.invoke()}, " +
            "windows $windows, animations x${ValueAnimator.getDurationScale()}"
    }

    /** All visible windows of the device, from the top one down: something of Android's may lie over the app. */
    private fun systemWindows(): String = shell("dumpsys window windows").split(Regex("(?=Window #\\d+ )")).drop(1)
        .filter { "isVisible=true" in it || "isOnScreen=true" in it }
        .joinToString { w -> w.lineSequence().first().substringAfter("Window{").substringBefore("}") + " " + Regex("frame=(\\[\\S*)").find(w)?.groupValues?.get(1) }

    /** The yellow frame is on the screen at the framed button. */
    private fun drawn(): Boolean {
        // The list may still be scrolling the button into sight: on a slow emulator that takes a while
        repeat(20) {
            pause(150)
            val box = onMain {
                for (root in WindowInspector.getGlobalWindowViews().reversed().flatMap(::roots)) {
                    val n = root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true).firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true } ?: continue
                    val at = IntArray(2).also { (root as View).getLocationOnScreen(it) }
                    val b = n.boundsInRoot
                    return@onMain Rect(b.left.toInt() + at[0], b.top.toInt() + at[1], b.right.toInt() + at[0], b.bottom.toInt() + at[1])
                }
                null
            } ?: return false
            val shot = instrumentation.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false) ?: return@repeat
            missed = "at ${box.toShortString()} of ${shot.width}x${shot.height}, ${onMain { surroundings() }}"
            box.inset(-12, -12)
            if (!box.intersect(0, 0, shot.width, shot.height)) return@repeat
            val px = IntArray(box.width() * box.height()).also { shot.getPixels(it, 0, box.width(), box.left, box.top, box.width(), box.height()) }
            missed += ", yellowish ${px.count { Color.red(it) > 150 && Color.green(it) > 110 && Color.blue(it) < Color.green(it) - 40 }}, most ${px.toList().groupingBy { it }.eachCount().maxBy { it.value }.let { "#%06X %d of %d".format(it.key and 0xFFFFFF, it.value, px.size) }}"
            if (px.count { abs(Color.red(it) - 0xFF) < 12 && abs(Color.green(it) - 0xC9) < 12 && abs(Color.blue(it) - 0x4D) < 16 } > 150) return true
        }
        // What the screen showed instead: device-tests.yml uploads these pictures when a test fails
        shell("mkdir -p /sdcard/Download/no-frame"); shell("screencap -p /sdcard/Download/no-frame/${SystemClock.elapsedRealtime()}.png")
        return false
    }

    private fun shown(label: String) = onMain { nodes().any { n -> label in words(n) } }

    private fun words(n: SemanticsNode): List<String> =
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            listOfNotNull(n.config.getOrNull(SemanticsActions.OnClick)?.label)

    private fun nodes(): List<SemanticsNode> = WindowInspector.getGlobalWindowViews().reversed().flatMap(::roots)
        .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }

    private fun roots(v: View): List<RootForTest> = when {
        !v.isShown -> emptyList()
        v is RootForTest -> listOf(v)
        v is ViewGroup -> (0 until v.childCount).flatMap { roots(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun waitUntil(what: String, ok: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 20_000
        while (!ok()) { check(SystemClock.elapsedRealtime() < end) { "waited too long: $what" }; pause(200) }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun pause(ms: Long) = SystemClock.sleep(ms)

    private fun shell(command: String): String {
        val out = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }.decodeToString()
    }

    private companion object {
        val TRACK = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><wpt lat="40.01" lon="-40.01"><name>Test point</name></wpt><trk><name>Test track</name><trkseg>""" +
            (0..50).joinToString("") { """<trkpt lat="${40.0 + it * 0.001}" lon="-40.0"/>""" } + "</trkseg></trk></gpx>"
        const val FOLLOWING = "Following Reverse or stop"
        const val UP = RemoteKeys.DPAD_UP
        const val DOWN = RemoteKeys.DPAD_DOWN
        const val LEFT = RemoteKeys.DPAD_LEFT
        const val RIGHT = RemoteKeys.DPAD_RIGHT
        const val A = RemoteKeys.ENTER
        const val B = RemoteKeys.ESCAPE
        const val ROCKER_UP = RemoteKeys.F6
    }
}
