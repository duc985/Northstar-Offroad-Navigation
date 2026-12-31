package app.northstar.device

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.MainActivity
import app.northstar.core.nav.GpsFix
import app.northstar.guide.Screen
import app.northstar.location.LastPosition
import app.northstar.location.Navigation
import app.northstar.settings.ScreenOrientation
import app.northstar.settings.Settings
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The emergency card without GPS: never the middle of the map, only what the GPS measured, with its age. Made-up places in
 * the Atlantic; "Share position" is never pressed.
 */
@RunWith(AndroidJUnit4::class)
class SosDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val screen by lazy { Screen(instrumentation, File(context.cacheDir, "sos")) }
    private lateinit var app: ActivityScenario<MainActivity>

    @Before
    fun open() {
        location(false) // the emulator's own GPS would deliver a position by itself
        Settings(context).apply { orientation = ScreenOrientation.LANDSCAPE; saveLastPosition(50.0, -30.0, 12) }
        app = ActivityScenario.launch(MainActivity::class.java)
        screen.waitFor("SOS", 30_000)
    }

    @After
    fun close() { app.close(); location(true) }

    @Test
    fun onlyMeasuredPositions() {
        screen.press("SOS")
        screen.waitFor("NO POSITION KNOWN", 10_000)
        screen.waitFor("Location is switched off: switch it on in the Android settings.", 5_000)
        instrumentation.runOnMainSync {
            Navigation.onFix(GpsFix(30.12345, -40.54321, 0.0, null, 5.0, System.currentTimeMillis(), receivedAtMs = SystemClock.elapsedRealtime()))
        }
        screen.waitFor("30.12345, -40.54321", 5_000)
        // As after a restart of the app: read from the storage, no longer current
        SystemClock.sleep(1_000)
        instrumentation.runOnMainSync { LastPosition.init(context) }
        screen.waitFor("NO GPS NOW · last position, less than 1 min old", 10_000)
        screen.waitFor("30.12345, -40.54321", 5_000)
    }

    /** A tap beside the buttons leaves the position on the screen, "Close" takes it away. */
    @Test
    fun closesOnlyWithClose() {
        screen.press("SOS")
        screen.waitFor("NO POSITION KNOWN", 10_000)
        SystemClock.sleep(1_000)
        screen.device.click(screen.device.displayWidth / 2, screen.device.displayHeight / 3)
        SystemClock.sleep(1_000)
        assertTrue("still open", screen.shows("NO POSITION KNOWN"))
        screen.press("Close")
        SystemClock.sleep(1_000)
        assertFalse("closed", screen.shows("NO POSITION KNOWN"))
    }

    private fun location(on: Boolean) {
        val out = instrumentation.uiAutomation.executeShellCommand("cmd location set-location-enabled $on")
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() } // until it is done
    }
}
