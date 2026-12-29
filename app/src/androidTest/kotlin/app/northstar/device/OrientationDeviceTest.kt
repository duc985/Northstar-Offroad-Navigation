package app.northstar.device

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.MainActivity
import app.northstar.settings.ScreenOrientation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A display that follows the app's orientation, and one that ignores it as the DMD Nor7 does (portrait emulator). */
@RunWith(AndroidJUnit4::class)
class OrientationDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    private fun shell(command: String) {
        val out = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
    }

    /** The saved choice after the app was open long enough to see whether the display turns. */
    private fun choiceAfterStart(displayIgnoresApps: Boolean): ScreenOrientation {
        shell("wm set-ignore-orientation-request $displayIgnoresApps")
        prefs.edit().putInt("orientation", ScreenOrientation.LANDSCAPE.ordinal).commit()
        ActivityScenario.launch(MainActivity::class.java).use { SystemClock.sleep(10_000) }
        return ScreenOrientation.entries[prefs.getInt("orientation", -1)]
    }

    @After
    fun restore() = shell("wm set-ignore-orientation-request false")

    @Test
    fun landscapeStaysWhereTheDisplayTurns() = assertEquals(ScreenOrientation.LANDSCAPE, choiceAfterStart(displayIgnoresApps = false))

    @Test
    fun autoWhereTheDisplayStays() {
        assertEquals(ScreenOrientation.AUTO, choiceAfterStart(displayIgnoresApps = true))
        // Remembered, so the settings leave out "Turn by 180°" after a restart too
        assertTrue(context.getSharedPreferences("device", Context.MODE_PRIVATE).getBoolean("ignoresOrientation", false))
    }
}
