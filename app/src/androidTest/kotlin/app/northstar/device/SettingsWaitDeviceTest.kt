package app.northstar.device

import android.content.Context
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.northstar.MainActivity
import app.northstar.download.DownloadHub
import app.northstar.download.DownloadJob
import app.northstar.download.DownloadRequest
import app.northstar.download.Phase
import app.northstar.settings.SettingsBackup
import app.northstar.settings.SettingsSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Settings loaded during a download wait for the next start. A restart would end the app's process and with it this test,
 * so getting to its end is the proof that there was none.
 */
@RunWith(AndroidJUnit4::class)
class SettingsWaitDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun noRestartDuringADownloadNorWhenTheScreenIsMadeAnew() {
        val file = File(context.cacheDir, "settings-wait.json")
        val aside = File(context.filesDir, "settings-incoming.json")
        val job = DownloadJob(DownloadRequest.Terrain("Test", emptyList()), Phase.DOWNLOADING)
        try {
            DownloadHub.put(job)
            file.writeText(SettingsBackup.text(context))
            assertTrue(SettingsSync.take(context, SettingsBackup.pick(context, Uri.fromFile(file))))
            ActivityScenario.launch(MainActivity::class.java).use {
                Thread.sleep(8_000)
                assertEquals(Lifecycle.State.RESUMED, it.state)
                // The download is done; turning the screen is no new start
                DownloadHub.put(job.copy(phase = Phase.DONE))
                it.recreate()
                Thread.sleep(8_000)
                assertEquals(Lifecycle.State.RESUMED, it.state)
            }
            assertTrue("still waiting", aside.exists())
        } finally { DownloadHub.put(job.copy(phase = Phase.DONE)); DownloadHub.clearFinished(); aside.delete(); file.delete() }
    }
}
