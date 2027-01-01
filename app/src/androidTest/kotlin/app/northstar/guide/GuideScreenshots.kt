package app.northstar.guide

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import app.northstar.MainActivity
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.GpxRecording
import app.northstar.core.gpx.RecordedWaypoints
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.remote.RemoteKeys
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.search.NamedPlace
import app.northstar.fuel.FuelTrip
import app.northstar.gpx.GpxRepository
import app.northstar.location.LocationHub
import app.northstar.modules.Modules
import app.northstar.obd.ObdHub
import app.northstar.obd.ObdLink
import app.northstar.obd.ObdState
import app.northstar.recording.TrackRecorder
import app.northstar.routing.RouteNavigator
import app.northstar.routing.TrackDetour
import app.northstar.search.Destination
import app.northstar.settings.ClockFormat
import app.northstar.settings.DistanceUnits
import app.northstar.settings.ScreenOrientation
import app.northstar.settings.Settings
import app.northstar.settings.SettingsSync
import app.northstar.settings.TemperatureUnits
import app.northstar.settings.VolumeUnits
import app.northstar.ui.lastSettingsCategory
import java.io.File
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Takes the pictures of the user guide (docs/images): every scene starts the app afresh, goes to a screen like a rider
 * and saves what is there. Run by tools/guide-screenshots.sh, which prepares the emulator (map of Wales, terrain).
 * A scene that fails is reported at the end; the others are still taken. New picture: add it to a scene here and to a page
 * of the guide.
 */
@RunWith(AndroidJUnit4::class)
class GuideScreenshots {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val screen by lazy { Screen(instrumentation, File(context.getExternalFilesDir(null), "guide")) }
    private val repo = GpxRepository(context)
    private val settings = Settings(context)
    private val tracks = demoTracks()
    private val main = tracks.first()
    /** Sections of the main track: only for the scene with a long list, where search and filter appear (from six tracks on). */
    private val sections = main.points.chunked(main.points.size / 4 + 1).mapIndexed { i, points -> DemoTrack("Elan Valley ${i + 1}", points) }
    private val gps = DemoRide(context)
    private val failed = mutableListOf<String>()

    /** Only these scenes (`-e scenes gpx,search`): the script starts them one by one, so that one that hangs costs only itself. */
    private val only = InstrumentationRegistry.getArguments().getString("scenes")?.split(',')?.filter(String::isNotBlank).orEmpty()

    @Test
    fun takePictures() {
        // Right after the emulator's start the shared storage can still be missing
        val end = SystemClock.elapsedRealtime() + 60_000
        while (context.getExternalFilesDir(null) == null && SystemClock.elapsedRealtime() < end) SystemClock.sleep(500)
        if (repo.loadAll().isEmpty()) {
            for (t in tracks) repo.importFile(gpx(t))
            repo.importFile(File(context.cacheDir, "Day trip.gpx").apply { writeText(POIS) })
        }
        FuelTrip.setTank(17.0); FuelTrip.setConsumption(4.5)
        gps.ride(main.points, 300.0)
        val thread = gps.start()
        try {
            dashboards()
            maps()
            overlays()
            settingsPages()
            modules()
            gpxPages()
            mapPages()
            groupRide()
        } finally {
            gps.stop(); thread.join(3_000)
        }
        check(failed.isEmpty()) { "Pictures missing (${failed.size}):\n" + failed.joinToString("\n") }
    }

    // ---- the scenes ----

    private fun dashboards() {
        scene("dashboard", at = 700.0) {
            settled()
            picture("dashboard")
        }
        // No track followed: the nearest fuel station in the fuel panel and on the map
        scene("nearest-fuel", follow = false, at = 700.0) {
            settled(); tap("Map"); pause(12_000); picture("nearest-fuel")
            tap("Fairfield", start = true); waitFor("Navigate here")
        }
        // One push of the joystick over the DMD cable: the yellow frame appears on "GPX"
        scene("remote-frame", at = 700.0, prepare = { module("remote", true) }) {
            settled()
            for (extra in listOf("key_press", "key_release")) {
                context.sendBroadcast(Intent("com.thorkracing.wireddevices.keypress").putExtra(extra, RemoteKeys.DPAD_RIGHT)); pause(150)
            }
            pause(1_000); picture("remote-frame")
        }
        scene("apps-dashboard", at = 700.0) {
            settled(); tap("Home")
            pause(1_500); picture("apps-dashboard")
        }
        scene("sos") {
            settled(); tap("SOS")
            pause(1_500); picture("sos")
        }
        scene("portrait", at = 900.0, prepare = { settings.orientation = ScreenOrientation.PORTRAIT }) {
            settled(); picture("portrait")
            tap("Home"); pause(1_500); picture("portrait-fuel")
            tap("Settings"); pause(1_000); picture("settings-portrait")
        }
        // The same on a phone of 6.3": five buttons, and one on the map for the whole map
        scene("portrait-phone", at = 900.0, prepare = { shell("wm size 1080x2400"); shell("wm density 420"); settings.orientation = ScreenOrientation.PORTRAIT }) {
            try { settled(); picture("portrait-phone") } finally { shell("wm size 1280x800"); shell("wm density 213") }
        }
        scene("us-units", at = 700.0, prepare = {
            settings.distanceUnits = DistanceUnits.MILES; settings.temperatureUnits = TemperatureUnits.FAHRENHEIT
            settings.clockFormat = ClockFormat.H12; settings.volumeUnits = VolumeUnits.GALLONS
        }) { settled(); picture("dashboard-us-units") }
        scene("obd2", at = 700.0, prepare = { settings.obdEnabled = true }) {
            waitFor("Settings")
            engine(ObdState(ObdLink.CONNECTED, "vLinker MC", 3400, 84, 14.1))
            settled(); picture("obd2-live")
            engine(ObdState(ObdLink.CONNECTED, "vLinker MC", 3400, 84, 14.1, listOf("P0301", "P0171")))
            pause(1_000); picture("obd2-fault-lamp")
            tap("Engine fault"); picture("obd2-fault-codes")
            tap("Clear …"); picture("obd2-fault-clear")
        }
    }

    private fun maps() {
        scene("map-following", at = 1_300.0) { settled(); tap("Map"); pause(12_000); picture("map-following") }
        scene("map-surface", follow = false, at = 1_300.0, prepare = { settings.colorBySurface = true }) {
            settled(); tap("Map"); tap("Zoom out"); pause(15_000); picture("map-surface")
        }
        scene("map-dock", at = 1_300.0) { settled(); tap("Map"); pause(1_500); picture("map-dock") }
        scene("map-off-track", at = 1_600.0, aside = 140.0) {
            settled(); tap("Map"); pause(12_000); picture("map-off-track")
            tap("Back to track", start = true); pause(800); picture("back-to-track")
        }
        scene("map-point", at = 1_300.0) {
            settled(); tap("Map"); pause(1_000)
            device.swipe(device.displayWidth / 2, device.displayHeight / 2, device.displayWidth * 2 / 5, device.displayHeight * 2 / 5, 30)
            pause(4_000); tapAt(0.5, 0.5); pause(1_000)
            waitFor("This point"); picture("map-point")
        }
        scene("map-track-info", follow = false, at = 1_300.0) {
            // Not followed: the rider is on the track, a quarter of the map's height below the middle (track up)
            settled(); tap("Map"); pause(12_000); tapAt(0.5, 0.75)
            waitFor("Color on the map"); waitUntil("track analysis", 60_000) { !shows("Analysing", start = true) }
            check(shows("Start")) { "no Start button in the info of the tapped track" }
            pause(1_500); picture("map-track-info")
            // Longer than "Crosshair off after": what was asked for stays, and returns after a while of riding
            tap("Show on map"); pause(14_000)
            check(shows("Back to my position")) { "the map did not stay at the track" }
            picture("map-track-shown")
            waitUntil("return to the position while riding", 40_000) { !shows("Back to my position") }
        }
        scene("map-poi-info", follow = false, at = 1_300.0) {
            // Shown from the list the POI is right under the crosshair: the tap opens the POI, not "This point"
            openGpx(); scrollTo("List the POIs"); tap("List the POIs"); scrollTo("Picnic stop"); tap("Picnic stop")
            pause(1_500); tap("Map"); pause(3_000); tapAt(0.5, 0.51)
            waitFor("Navigate here"); waitUntil("address") { !shows("Looking it up", start = true) }
            check(!shows("This point")) { "the point menu instead of the POI" }
            pause(800); picture("map-poi-info")
        }
        // No picture: only a check that the map's own symbols answer a tap like the rider's POIs
        scene("map-symbol", follow = false, at = 40.0) {
            settled(); tap("Map"); tap("Search place"); pause(800); tap("Fuel station")
            waitFor("Fairfield Filling Station", 30_000); tap("Fairfield Filling Station"); pause(6_000); tapAt(0.5, 0.51)
            waitFor("Save as POI"); check(!shows("This point")) { "the point menu instead of the fuel station" }
        }
        // Real routes: the emulator has the routing file of Wales (tools/guide-screenshots.sh)
        scene("route", follow = false, at = 40.0) {
            settled(); rideRoute(150.0)
            tap("Map"); pause(12_000); picture("route")
        }
        scene("route-options", follow = false, at = 40.0) {
            settled(); rideRoute(1_500.0)
            tap("Map"); pause(8_000); tap("Route options"); pause(800); picture("route-options")
            tap("Road blocked"); tap("500 m"); waitFor("Take detour", 60_000); pause(800); picture("road-blocked")
        }
        scene("other-route", follow = false, at = 40.0) {
            settled(); rideRoute(150.0)
            tap("Map"); pause(8_000); tap("Route options"); tap("Other route")
            waitFor("Take other", 90_000); pause(8_000); picture("other-route")
        }
        // Leaves the track for a fuel station, stands there, and is offered the ways back
        scene("way-back", at = 1_800.0) {
            settled(); tap("Map"); pause(3_000); tap("Fuel ", start = true); tap("Offline")
            waitUntil("route to the station", 60_000) { RouteNavigator.active.value != null && TrackDetour.state.value != null }
            val way = RouteNavigator.active.value!!.route.points
            gps.ride(way, way.zipWithNext { a, b -> distanceMeters(a.toGeoPoint(), b.toGeoPoint()) }.sum(), kmh = 0.0)
            waitFor("Where you turned off", 60_000); pause(10_000); picture("way-back")
        }
        // Without the routing file: offline routing says so and offers it
        scene("routing-files", follow = false, at = 40.0, prepare = { routingFile(false) }) {
            settled()
            Destination.set(NamedPlace("Elan Valley", "Map point", main.points.last().lat, main.points.last().lon))
            tap("Map"); tap("Offline")
            waitFor("Download routing files", 60_000); check(shows("Not now")) { "no button Not now" }
            pause(8_000); picture("routing-files")
        }
        scene("search", follow = false, at = 40.0) {
            settled(); tap("Map"); tap("Search place"); pause(800)
            tap("Fuel station"); waitUntil("search") { !shows("Searching the maps …") }
            pause(1_500); picture("search")
        }
        scene("map-themes") {
            settled(); tap("Map"); tap("Map theme"); pause(1_000); picture("map-themes")
        }
    }

    private fun overlays() {
        scene("byways", at = 1_500.0, prepare = { module("overlays", true) }) {
            openSettings("Map")
            scrollTo("Wales", toY = 0.5); tap("Wales")
            waitUntil("question about the region") { shows("Download (", start = true) || shows("Show on map") }
            pause(500); picture("byways-dialog")
            if (shows("Download (", start = true)) tap("Download (", start = true) else tap("Show on map")
            // GitHub sometimes doesn't answer an emulator in the cloud: the region is tapped again then
            for (attempt in 1..3) {
                waitUntil("byways of Wales", 90_000) { shows("Data: ", start = true) || shows("“Wales” could not be downloaded", start = true) }
                if (shows("Data: ", start = true)) break
                check(attempt < 3) { "the byways of Wales could not be downloaded" }
                Log.w(TAG, "byways: download failed, again")
                pause(15_000); scrollTo("Wales", toY = 0.5); tap("Wales"); tap("Download (", start = true)
            }
            scrollToSection("UK byways overlays (offline)"); picture("settings-byways")
            closeAll()
            settled(); tap("Map"); pause(13_000); picture("byways-dots")
            tapAt(0.5, 0.45)
            if (shows("Close")) tap("Close") // hit the track or a symbol: the buttons are asked for beside it then
            if (!shows("Zoom out")) tapAt(0.3, 0.6)
            repeat(3) { tap("Zoom out") }
            pause(14_000); picture("byways-map")
        }
    }

    private fun settingsPages() {
        scene("settings-dashboard") { openSettings("Dashboard"); picture("settings-dashboard") }
        scene("settings-map") {
            openSettings("Map"); picture("settings-map-1")
            scrollToSection("Map display"); picture("settings-map-2")
            scrollTo("Accent color", start = true); picture("settings-map-3")
            tap("Map POI categories"); pause(800); picture("poi-categories")
        }
        scene("settings-tracks") { openSettings("Tracks"); picture("settings-tracks") }
        scene("settings-pois") { openSettings("POIs"); pause(1_500); picture("settings-pois") }
        scene("settings-gps-fuel") { openSettings("GPS & Fuel"); picture("settings-gps-fuel") }
        scene("settings-obd2") {
            openSettings("OBD2"); picture("settings-obd2")
            tap("Adapter: automatic"); pause(800); picture("obd2-adapter")
        }
        scene("settings-remote", prepare = { module("remote", true) }) { openSettings("Remote"); picture("settings-remote") }
        // The debug build's own camera and messages: no camera and no iPhone needed
        scene("camera", at = 1_300.0, prepare = { module("camera", true) }) {
            settled(); openSettings("Camera")
            if (!shows("Demo Cam", start = true)) { scrollTo("Add camera", toY = 0.5); tap("Add camera"); tap("Demo Cam", start = true) }
            pause(1_500); scrollTo("Demo Cam", start = true, toY = 0.3)
            runCatching { waitUntil("the camera found", 30_000) { !shows("Looking for the camera", start = true) } }
            pause(1_000); picture("settings-camera")
            closeAll(); tap("Map"); pause(8_000); tap("Demo Cam", start = true)
            waitFor("Demo Cam: recording", 60_000, start = true); pause(4_000); picture("camera-tile")
        }
        scene("iphone", at = 1_300.0, prepare = { module("phone", true) }) {
            settled(); openSettings("iPhone"); picture("settings-iphone")
            closeAll(); tap("Map"); pause(10_000)
            demoMessage(); waitFor("Anna Example", 5_000, start = true); pause(700); picture("iphone-message")
        }
        scene("settings-lora", prepare = { module("group", true) }) { openSettings("LoRa"); picture("settings-lora") }
        scene("settings-system") {
            openSettings("System"); picture("settings-units")
            scrollTo("About Northstar"); scrollToEnd("About Northstar"); picture("settings-system")
        }
        scene("settings-us-lands", prepare = { module("publiclands", true) }) {
            openSettings("Map"); scrollToSection("US public lands overlays (offline)"); picture("settings-us-lands")
        }
        scene("about") { tap("Settings"); tap("About Northstar"); pause(800); picture("about") }
    }

    private fun modules() {
        scene("functions", prepare = { module("autostart", true); module("recording", true) }) {
            openSettings("System"); scrollTo("Functions"); tap("Functions", last = true)
            pause(800); picture("functions")
            scrollTo("Ride recording"); picture("functions-modules")
            scrollTo("Start with the device"); picture("autostart")
        }
        scene("recording", at = 1_300.0, prepare = { module("recording", true) }) {
            settled(); tap("Map")
            // The first 20 s after the GPS start are not recorded
            tap("Record ride"); pause(35_000)
            Modules.byId("recording")!!.onMapButton()
            pause(1_500); picture("recording")
            tap("Finish"); picture("recording-finish")
        }
    }

    private fun gpxPages() {
        scene("gpx") {
            openGpx(); pause(1_500); picture("gpx")
            tap("Delete file"); pause(800); picture("gpx-delete")
        }
        scene("gpx-search", prepare = { for (t in sections) repo.importFile(gpx(t)) }) {
            openGpx(); pause(1_500); picture("gpx-long-list")
            tap("Search tracks"); type("Elan"); pause(4_000); picture("gpx-search")
        }
        scene("track-info") {
            openGpx(); tap("Track info")
            waitUntil("track analysis", 60_000) { !shows("Analysing", start = true) }
            pause(1_500); picture("track-info")
        }
        scene("recording-info", prepare = { demoRecording() }) {
            openGpx(); scrollTo("Elan Valley ride", toY = 0.5); pause(800); picture("gpx-recordings")
            press("Recording info"); waitUntil("figures of the recording") { shows("Climb") }
            pause(800); picture("recording-info")
            tap("Rename", last = true); type("Elan Valley, Sunday"); tap("Save", last = true)
            waitFor("Elan Valley, Sunday")
        }
        // Away from the track: all three ways can be chosen
        scene("start-dialog", follow = false, at = 1_300.0, aside = 700.0) {
            settled(); openGpx(); tap("Start"); waitFor("Navigate to the start"); pause(1_000); picture("start-dialog")
        }
        scene("pois") {
            openGpx(); scrollTo("List the POIs"); tap("List the POIs"); scrollTo("POI info")
            press("POI info")
            waitFor("Close"); waitUntil("address") { !shows("Looking it up", start = true) }
            pause(800); picture("poi-info")
            tap("Close", last = true); press("Edit POI"); pause(800); picture("poi-edit")
        }
    }

    private fun mapPages() {
        scene("map-pages") {
            openSettings("Map"); scrollTo("Installed maps & terrain")
            tap("Installed maps & terrain"); pause(1_500); picture("installed-maps")
        }
        scene("download-maps") {
            openSettings("Map"); scrollTo("Download maps")
            tap("Download maps"); waitUntil("download page") { !shows("Installed maps & terrain") }
            pause(6_000); picture("download-maps")
            scrollTo("Search region"); type("Malta"); scrollTo("Malta", toY = 0.6)
            tap("Download", last = true) // the first ones belong to the world maps
            waitFor("Together", 30_000, start = true); pause(6_000); picture("map-download")
        }
    }

    private fun groupRide() {
        scene("group", at = 700.0, prepare = { module("group", true) }) {
            settled(); openSettings("LoRa")
            scrollTo("Demo riders (test)", start = true); tap("Demo riders (test)"); pause(6_000)
            scrollToSection("Group"); tap("Create group", last = true)
            type("Elan 2026"); tap("Create", last = true)
            waitFor("Group “", start = true); pause(1_000); picture("group-setup")
            scrollToSection("LoRa users nearby", start = true); picture("lora-users")
            tap("Add to group"); pause(800); picture("lora-add")
        }
        scene("group-map", at = 700.0, prepare = { module("group", true) }) {
            settled(); openSettings("LoRa")
            scrollTo("Demo riders (test)", start = true); tap("Demo riders (test)")
            closeAll()
            tap("Map"); pause(1_000); tap("Zoom out")
            // Comes 36 s after the demo's start; the meeting point 16 s later takes its place
            waitFor("Tom: ", 70_000, start = true)
            pause(1_500); picture("group-map")
            Modules.byId("group")!!.onMapButton(); pause(1_200); picture("group-messages")
        }
    }

    // ---- helpers ----

    /** One start of the app: riding at [at] m of the main track (followed unless [follow] is false), [aside] m beside it. */
    private fun scene(name: String, follow: Boolean = true, at: Double = 700.0, aside: Double = 0.0, prepare: () -> Unit = {}, steps: Screen.() -> Unit) {
        if (only.isNotEmpty() && name !in only) return
        val started = System.currentTimeMillis()
        try {
            Log.i(TAG, "$name …")
            defaults()
            for (m in Modules.all) module(m.id, false)
            routingFile(true)
            repo.activeKey = if (follow) "${main.file}#0" else null
            repo.activeReversed = false
            prepare()
            gps.ride(main.points, at, asideM = aside)
            start(); screen.steps()
            Log.i(TAG, "$name done, ${(System.currentTimeMillis() - started) / 1000} s")
        } catch (e: Throwable) {
            Log.e(TAG, name, e)
            runCatching { Log.e(TAG, "On the screen: ${screen.words()}") }
            runCatching { screen.picture("FAILED-$name") }
            runCatching { Log.e(TAG, "Map: following ${repo.activeKey}, destination ${Destination.place.value?.kind}") }
            failed += "$name: ${e.message}"
        } finally {
            instrumentation.runOnMainSync { RouteNavigator.stop(); TrackDetour.forget(); Destination.set(null); activities().forEach { it.finish() } }
            SystemClock.sleep(1_500)
        }
    }

    /** Not ActivityScenario: it waits until the app has nothing to do, and with a moving map that may never come. */
    private fun start() {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        screen.waitFor("Settings", 30_000)
    }

    /** Reads the answer to the end: only then the command is done. */
    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun activities() = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)

    private fun defaults() = with(settings) {
        orientation = ScreenOrientation.LANDSCAPE
        distanceUnits = DistanceUnits.KM; temperatureUnits = TemperatureUnits.CELSIUS
        clockFormat = ClockFormat.H24; volumeUnits = VolumeUnits.LITERS
        showStatusLine = true
        // The map opens at the last place and zoom: near enough to see lanes and the track
        saveLastPosition(main.points.first().lat, main.points.first().lon, MAP_ZOOM)
        obdEnabled = false
        for (t in sections) repo.deleteFile(t.file)
        // The question for a sync folder at the first start would cover every picture
        SettingsSync.setFolderAsked(context)
        RouteNavigator.setProfile(RouteProfile.ROAD); RouteNavigator.setAvoid(RouteAvoid.NONE)
        colorBySurface = false
        overviewMap = false; elevationCard = false; showSpeed = false
        aheadCard = true; aheadBar = true; aheadSurface = true; aheadArrival = true
    }

    /** Map drawn, position known, height shown (held back in the first seconds after the GPS start). */
    private fun Screen.settled() {
        waitUntil("GPS height", 60_000) { LocationHub.state.value?.altitudeM != null }
        pause(7_000)
    }

    /** The GPX page shows distances: with a position, but without waiting for map and height. */
    private fun Screen.openGpx() {
        waitUntil("position", 60_000) { LocationHub.state.value != null }
        tap("GPX"); waitFor("Track info")
    }

    private fun Screen.openSettings(section: String) {
        tap("Settings")
        pause(500)
        scrollTo(section, toY = 0.5, left = true)
        tap(section)
        waitUntil("settings page $section") { lastSettingsCategory.title == section }
        pause(1_500)
    }

    private fun module(id: String, on: Boolean) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync { Modules.setEnabled(Modules.byId(id)!!, on) }

    /** Engine data without an adapter: the search for one is stopped, then its result is written. */
    @Suppress("UNCHECKED_CAST")
    private fun engine(s: ObdState) {
        ObdHub.stop()
        val f = ObdHub::class.java.getDeclaredField("_state").apply { isAccessible = true }
        (f.get(ObdHub) as MutableStateFlow<ObdState>).value = s
    }

    /** A real offline route from here to a town, ridden from [startM] on. */
    private fun Screen.rideRoute(startM: Double) {
        val offline = checkNotNull(RouteNavigator.provider("Offline")) { "no offline routing" }
        instrumentation.runOnMainSync { Destination.set(TOWN); RouteNavigator.start(offline, TOWN) }
        waitUntil("route", 60_000) { RouteNavigator.active.value != null }
        gps.ride(RouteNavigator.active.value!!.route.points, startM)
        pause(3_000)
    }

    /** Puts the routing file of Wales in its place, or beside it. */
    private fun routingFile(there: Boolean) {
        val folder = File(context.getExternalFilesDir(null), "brouter")
        val file = File(folder, "W5_N50.rd5"); val aside = File(folder, "aside")
        if (there && aside.exists()) aside.renameTo(file)
        if (!there && file.exists()) check(file.renameTo(aside)) { "routing file could not be put aside" }
        check(file.exists() == there) { "routing file of Wales: there = ${file.exists()}" }
    }

    /** "Demo message" of the iPhone page, but with the map in front: it is gone after 5 seconds. The class is internal to its module. */
    private fun demoMessage() = instrumentation.runOnMainSync {
        val hub = Class.forName("app.northstar.phone.PhoneHub")
        hub.getMethod("demo", Boolean::class.javaPrimitiveType).invoke(hub.getField("INSTANCE").get(null), false)
    }

    private class DemoTrack(val name: String, val points: List<TrackPoint>) { val file = "$name.gpx" }

    /** assets/guide/tracks.txt of the test app. */
    private fun demoTracks(): List<DemoTrack> {
        val found = linkedMapOf<String, MutableList<TrackPoint>>()
        InstrumentationRegistry.getInstrumentation().context.assets.open("guide/tracks.txt").bufferedReader().forEachLine { line ->
            when {
                line.startsWith("#") || line.isBlank() -> Unit
                line.startsWith("= ") -> found[line.drop(2)] = mutableListOf()
                else -> line.split(',').let { (lat, lon) -> found.values.last() += TrackPoint(lat.toDouble(), lon.toDouble()) }
            }
        }
        return found.map { (name, points) -> DemoTrack(name, points) }
    }

    private fun gpx(t: DemoTrack) = File(context.cacheDir, t.file).apply {
        writeText(
            """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>${t.name}</name><trkseg>""" +
                t.points.joinToString("") { """<trkpt lat="${it.lat}" lon="${it.lon}"/>""" } + "</trkseg></trk></gpx>",
        )
    }

    /** A finished recording of a made-up ride along the demo track: hills, a break and a waypoint. The only one in the list. */
    private fun demoRecording() {
        val folder = TrackRecorder.dir(context).apply { listFiles()?.forEach { it.delete() } }
        val start = 1_781_430_300_000L // 14 June 2026, 10:45 in Wales
        var ms = start; var m = 0.0
        val lines = main.points.mapIndexed { i, p ->
            if (i > 0) {
                val d = distanceMeters(main.points[i - 1].toGeoPoint(), p.toGeoPoint())
                m += d; ms += (d / (7 + 4 * sin(m / 400)) * 1000).toLong().coerceAtLeast(1_000)
                if (i == main.points.size / 2) ms += 14 * 60_000
            }
            GpxRecording.point(p.lat, p.lon, 230 + 60 * sin(m / 700), ms)
        }
        val waypoint = RecordedWaypoints.line(main.points[20].lat, main.points[20].lon, null, start, "WP 10:50", "Marked")
        File(folder, "Elan_Valley_ride.gpx").apply {
            writeText(GpxRecording.header("Elan Valley ride", listOf(waypoint.trimEnd())) + lines.joinToString("") + GpxRecording.FOOTER)
            setLastModified(ms)
        }
    }

    private companion object {
        const val TAG = "Guide"
        const val MAP_ZOOM = 14
        /** About 25 km from the demo track; there is another way, and a detour near the start. */
        val TOWN = NamedPlace("Builth Wells", "Town", 52.149, -3.405)

        /** Made-up POIs along the demo track. */
        const val POIS = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
<wpt lat="52.3010" lon="-3.5105"><name>Fuel Rhayader</name><sym>Gas Station</sym></wpt>
<wpt lat="52.3125" lon="-3.5410"><name>Viewpoint</name><sym>Scenic Area</sym></wpt>
<wpt lat="52.3189" lon="-3.5655"><name>Picnic stop</name><sym>Parking Area</sym></wpt></gpx>"""
    }
}
