package app.northstar.device

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.northstar.MainActivity
import app.northstar.crash.CrashLog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The start after a crash. tools/device-tests.sh crashes the app before (`am crash`): that would end a test, too. */
@RunWith(AndroidJUnit4::class)
class CrashReportDeviceTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun tap(text: String) {
        val o = device.wait(Until.findObject(By.text(text)), 20_000)
        assertNotNull("“$text” is not on the screen", o)
        o.click()
    }

    @Test
    fun reportIsOfferedAndDeleted() {
        val dir = File(ApplicationProvider.getApplicationContext<Context>().filesDir, "crash")
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Report")
            assertNotNull(device.wait(Until.findObject(By.textStartsWith("Northstar crash report")), 5_000))
            val report = CrashLog.report.value!!
            assertTrue(report, "CrashedByAdbException" in report && "    at android." in report)
            tap("Delete"); tap("Delete report")
            assertTrue(device.wait(Until.gone(By.text("Crash report")), 5_000))
            assertNull(CrashLog.report.value)
            assertEquals(emptyList<String>(), dir.list().orEmpty().toList())
        }
    }
}
