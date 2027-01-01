package app.northstar.device

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.northstar.settings.SettingsBackup
import app.northstar.settings.SettingsFile
import app.northstar.settings.SettingsSync
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Settings to a file and back with Android's own JSON, preferences and file access (all three are fakes on the JVM). */
@RunWith(AndroidJUnit4::class)
class SettingsBackupDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = File(context.cacheDir, "settings-test.json")
    private val uri = Uri.fromFile(file)
    private fun load() = SettingsBackup.load(context, SettingsBackup.pick(context, uri).bytes)
    private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val used = listOf("ui", "fuel", "trips", "routing", "tracks", "destination")

    @Before @After
    fun clean() { for (n in used) prefs(n).edit().clear().commit(); file.delete() }

    @Test
    fun everyKindOfValueComesBack() {
        prefs("ui").edit().putBoolean("night", true).putInt("maxRpm", 9000).putFloat("mapScale", 1.4f)
            .putString("accentName", "RALLY “ä€”").putStringSet("mapPoiCategories", setOf("FUEL", "PARKING")).putLong("someTime", 1L shl 40).commit()
        prefs("fuel").edit().putFloat("tankL", 17.5f).commit()
        val before = used.associateWith { HashMap(prefs(it).all) }
        file.writeText(SettingsBackup.text(context))

        // Changed and added after saving: back to the saved state, additions gone
        prefs("ui").edit().clear().putInt("maxRpm", 5000).putBoolean("autoZoom", true).commit()
        prefs("fuel").edit().putFloat("tankL", 3f).commit()
        assertEquals(7, load())
        for (n in used) assertEquals(n, before[n], prefs(n).all)
    }

    /** "Load settings": nothing changes before the rider has confirmed, and the distances never do. */
    @Test
    fun aPickedFileIsNamedFirstAndLeavesTheDistances() {
        prefs("ui").edit().putInt("maxRpm", 9000).commit()
        prefs("trips").edit().putFloat("trip1Km", 5f).commit()
        prefs("fuel").edit().putFloat("sinceRefuelKm", 50f).commit()
        file.writeText(SettingsBackup.text(context))
        prefs("ui").edit().putInt("maxRpm", 5000).commit()
        prefs("trips").edit().putFloat("trip1Km", 120f).commit()
        prefs("fuel").edit().putFloat("sinceRefuelKm", 80f).commit()
        val picked = SettingsBackup.pick(context, uri)
        assertEquals("settings-test.json", picked.name)
        assertEquals(5000, prefs("ui").getInt("maxRpm", 0))
        SettingsBackup.load(context, picked.bytes)
        assertEquals(9000, prefs("ui").getInt("maxRpm", 0))
        assertEquals(120f, prefs("trips").getFloat("trip1Km", 0f))
        assertEquals(80f, prefs("fuel").getFloat("sinceRefuelKm", 0f))
    }

    @Test
    fun tracksAndPositionsStayOut() {
        prefs("tracks").edit().putString("active", "secret.gpx#0").putBoolean("sort_by_date", true).commit()
        prefs("destination").edit().putString("name", "Home").commit()
        prefs("routing").edit().putString("dest_name", "Home").putString("profile", "ROAD").commit()
        file.writeText(SettingsBackup.text(context))
        val text = file.readText()
        assertTrue("sort_by_date" in text)
        assertFalse("secret.gpx" in text || "Home" in text)
        prefs("tracks").edit().putString("active", "now.gpx#1").commit()
        load()
        assertEquals("now.gpx#1", prefs("tracks").getString("active", null))
    }

    /** What the sync folder's file does at the start: settings are taken over, the distances stay. */
    @Test
    fun aFilePutAsideIsReadAtTheStart() {
        val aside = File(context.filesDir, "settings-incoming.json")
        try {
            prefs("ui").edit().putInt("maxRpm", 9000).commit()
            prefs("fuel").edit().putFloat("sinceRefuelKm", 50f).commit()
            aside.writeText(SettingsBackup.text(context))
            prefs("ui").edit().putInt("maxRpm", 5000).commit()
            prefs("fuel").edit().putFloat("sinceRefuelKm", 80f).commit()
            SettingsSync.takeIncoming(context)
            assertEquals(9000, prefs("ui").getInt("maxRpm", 0))
            assertEquals(80f, prefs("fuel").getFloat("sinceRefuelKm", 0f))
            assertFalse(aside.exists())
            // Another device's settings: not in this one's file yet, so they still count as a change to save
            val file = SettingsFile(context)
            file.inStep("before", "own".toByteArray(), 1)
            aside.writeText(SettingsBackup.text(context))
            SettingsSync.takeIncoming(context)
            assertEquals("before", file.last!!.settings)
            // The own file: in step again
            aside.writeText(SettingsBackup.text(context))
            file.inStep("before", aside.readBytes(), 1)
            SettingsSync.takeIncoming(context)
            assertEquals(SettingsBackup.fingerprint(context), file.last!!.settings)
            aside.writeText("{broken")
            SettingsSync.takeIncoming(context)
            assertEquals(9000, prefs("ui").getInt("maxRpm", 0))
            assertFalse("not tried again", aside.exists())
        } finally { aside.delete(); prefs("settingsFile").edit().clear().commit() }
    }

    @Test
    fun aFileOfAnOlderVersionIsRead() {
        prefs("fuel").edit().putFloat("tankL", 12f).commit()
        file.writeText("""{"format":"northstar-settings","version":1,"ui":{"nightMode":{"t":"i","v":2},"mapScale":{"t":"f","v":1.25},
            "future":{"t":"x","v":1}},"unknownPart":{"a":{"t":"b","v":true}}}""")
        assertEquals(2, load())
        assertEquals(mapOf("nightMode" to 2, "mapScale" to 1.25f), prefs("ui").all)
        assertEquals("a part the file doesn't have stays", 12f, prefs("fuel").getFloat("tankL", 0f))
        assertTrue(prefs("unknownPart").all.isEmpty())
    }

    @Test
    fun aBrokenFileChangesNothing() {
        prefs("ui").edit().putInt("maxRpm", 9000).commit()
        val bad = listOf(
            "", "no json", """{"format":"other"}""", """{"format":"northstar-settings","ui":{"maxRpm":{"t":"i","v":1}},"fuel":{"tankL":{"t":"f","v":"full"}}}""",
            """{"format":"northstar-settings","x":"${"y".repeat(256 * 1024)}"}""",
        )
        for (text in bad) {
            file.writeText(text)
            assertThrows(text.take(60), Exception::class.java) { load() }
            assertEquals(mapOf("maxRpm" to 9000), prefs("ui").all)
        }
    }
}
