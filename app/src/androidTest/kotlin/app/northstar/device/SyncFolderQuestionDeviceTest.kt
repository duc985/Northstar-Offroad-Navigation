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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** First start: the question for the sync folder comes once. */
@RunWith(AndroidJUnit4::class)
class SyncFolderQuestionDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val question = By.text("Choose a sync folder?")

    @Test
    fun askedOnceAndNotAgainAfterLater() {
        context.getSharedPreferences("settingsFile", Context.MODE_PRIVATE).edit().remove("folderAsked").commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            assertNotNull("the question", device.wait(Until.findObject(question), 30_000))
            assertNotNull(device.findObject(By.text("Choose folder")))
            device.findObject(By.text("Later")).click()
            device.wait(Until.gone(question), 5_000)
            it.recreate()
            assertNull("asked again", device.wait(Until.findObject(question), 8_000))
        }
    }
}
