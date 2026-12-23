package app.northstar.device

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.northstar.MainActivity
import app.northstar.location.NavService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/** First start: location refused, then allowed. Needs a freshly installed app without permissions (tools/device-tests.sh). */
@RunWith(AndroidJUnit4::class)
class PermissionFlowDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun granted() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION") // still returns the app's own services
    private fun gpsRuns() = context.getSystemService(ActivityManager::class.java).getRunningServices(100)
        .any { it.service.className == NavService::class.java.name && it.foreground }

    private fun waitUntil(what: String, ok: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + TIMEOUT_MS
        while (!ok()) { assertTrue(what, SystemClock.elapsedRealtime() < end); SystemClock.sleep(200) }
    }

    /** Taps a button of Android's permission dialog. */
    private fun tap(ids: String) {
        val button = device.wait(Until.findObject(By.res(Pattern.compile(".*:id/($ids)"))), TIMEOUT_MS)
        assertNotNull("permission dialog with $ids", button)
        button.click()
    }

    @Test
    fun refusedThenAllowed() {
        assertFalse("run with tools/device-tests.sh: the app already has the permission", granted())

        // Refused (location, then notifications): the app stays usable, GPS doesn't start
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            tap(DENY)
            tap(DENY)
            waitUntil("app back in front") { app.state == Lifecycle.State.RESUMED }
            SystemClock.sleep(2_000) // the status is checked every second
            assertEquals(Lifecycle.State.RESUMED, app.state)
            assertFalse(granted())
            assertFalse("GPS service without permission", gpsRuns())
        }
        // Next start: asked again, allowed – GPS runs without another restart
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            tap(ALLOW)
            tap("$DENY|permission_deny_and_dont_ask_again_button")
            waitUntil("GPS service runs") { granted() && gpsRuns() }
            // GPS may start while the notification dialog is still closing
            waitUntil("app back in front") { app.state == Lifecycle.State.RESUMED }
        }
        waitUntil("GPS service stops with the app") { !gpsRuns() }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
        const val DENY = "permission_deny_button"
        const val ALLOW = "permission_allow_foreground_only_button"
    }
}
