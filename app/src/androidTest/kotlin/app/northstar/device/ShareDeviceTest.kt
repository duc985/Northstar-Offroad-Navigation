package app.northstar.device

import android.app.Instrumentation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.MainActivity
import app.northstar.gpx.GpxRepository
import app.northstar.guide.Screen
import app.northstar.settings.ScreenOrientation
import app.northstar.settings.Settings
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * GPX files from and to other apps and devices (Quick Share): a file in Downloads opens in Northstar, also a second time,
 * and a track goes out as a GPX file. Nothing is really sent. Made-up place in the Atlantic.
 */
@RunWith(AndroidJUnit4::class)
class ShareDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val screen by lazy { Screen(instrumentation, File(context.cacheDir, "share")) }
    private lateinit var app: ActivityScenario<MainActivity>
    private lateinit var received: Uri

    @Before
    fun open() {
        EmptyMap.write(File(context.getExternalFilesDir(null), "maps/Atlantic.map"), LAT - 0.1, LON - 0.1, LAT + 0.1, LON + 0.1)
        Settings(context).orientation = ScreenOrientation.LANDSCAPE
        received = checkNotNull(context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, "Shared tour.gpx") }))
        context.contentResolver.openOutputStream(received)!!.use { it.write(GPX.toByteArray()) }
        app = ActivityScenario.launch(MainActivity::class.java)
        screen.waitFor("Settings", 30_000)
    }

    @After
    fun close() { app.close(); context.contentResolver.delete(received, null, null) }

    @Test
    fun receivedFileOpensAndTrackGoesOut() {
        // Android knows no type for .gpx: this is why Northstar has to take unknown files
        assertEquals("application/octet-stream", context.contentResolver.getType(received))
        openReceived()
        screen.waitUntil("the track", 15_000) { files().size == 1 }

        // Deleted, then the same file opened again
        GpxRepository(context).run { delete(loadAll().single()) }
        openReceived()
        screen.waitUntil("the track again", 15_000) { files().size == 1 }

        val sent = Chooser().also(instrumentation::addMonitor)
        screen.tap("GPX"); screen.tap("Track info"); screen.tap("Share GPX file")
        screen.waitUntil("the choice of apps", 10_000) { sent.intent != null }
        instrumentation.removeMonitor(sent)
        val send = IntentCompat.getParcelableExtra(sent.intent!!, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("application/gpx+xml", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(GPX, context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use { it.moveToFirst(); it.getString(0) }
        assertEquals("Shared tour.gpx", name)
    }

    /** As a file manager does it: by the file's type only, so without the right filter in the manifest nothing is found. */
    private fun openReceived() = context.startActivity(
        Intent(Intent.ACTION_VIEW).setDataAndType(received, context.contentResolver.getType(received)).setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )

    private fun files() = GpxRepository(context).loadAll()

    /** Catches the system's "Share" sheet instead of opening it. */
    private class Chooser : Instrumentation.ActivityMonitor() {
        @Volatile var intent: Intent? = null
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.action != Intent.ACTION_CHOOSER) return null
            this.intent = intent
            return Instrumentation.ActivityResult(0, null)
        }
    }

    private companion object {
        const val LAT = 10.0
        const val LON = -30.0
        const val GPX = """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Shared tour</name><trkseg>
<trkpt lat="10.0" lon="-30.0"/><trkpt lat="10.01" lon="-30.0"/></trkseg></trk></gpx>"""
    }
}
