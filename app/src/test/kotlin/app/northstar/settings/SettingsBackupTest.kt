package app.northstar.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.northstar.testing.FakePrefs
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsBackupTest {
    @Test
    fun `a setting that is not in the file goes back to its default`() {
        val ui = FakePrefs().apply { edit().putBoolean("night", true).putInt("maxRpm", 9000).apply() }
        assertEquals(1, SettingsBackup.apply(mapOf("ui" to mapOf("maxRpm" to 8000))) { ui })
        assertEquals(mapOf<String, Any?>("maxRpm" to 8000), ui.all.toMap())
    }

    @Test
    fun `a ride being recorded goes on, also if recording is off in the file`() {
        for (file in listOf(mapOf("remote" to true), mapOf("recording" to false))) {
            val prefs = HashMap<String, FakePrefs>()
            val get = { name: String -> prefs.getOrPut(name) { FakePrefs() } }
            get("modules").edit().putBoolean("recording", true).apply()
            get("recording").edit().putString("file", "Ride_1.gpx").apply()
            SettingsBackup.apply(mapOf("modules" to file), prefs = get)
            assertEquals(true, get("modules").getBoolean("recording", false))
            // Nothing is being recorded: as in the file
            get("recording").edit().clear().apply()
            SettingsBackup.apply(mapOf("modules" to file), prefs = get)
            assertEquals(false, get("modules").getBoolean("recording", false))
        }
    }

    @Test
    fun `the tracks file keeps what is no setting`() {
        val tracks = FakePrefs().apply { edit().putString("followed", "a.gpx").putBoolean("sort_by_date", true).apply() }
        assertEquals(0, SettingsBackup.apply(mapOf("tracks" to mapOf("followed" to "b.gpx"))) { tracks })
        assertEquals(mapOf<String, Any?>("followed" to "a.gpx"), tracks.all.toMap())
    }

    @Test
    fun `a navigation under way neither comes from the file nor ends by it`() {
        val routing = FakePrefs().apply { edit().putString("dest_name", "Now").putString("provider", "brouter").putString("profile", "ROAD").apply() }
        val file = mapOf("dest_name" to "Then", "dest_lat" to "46.0", "profile" to "OFFROAD", "avoid_tolls" to true, "curvy" to true)
        assertEquals(3, SettingsBackup.apply(mapOf("routing" to file)) { routing })
        assertEquals(mapOf<String, Any?>("dest_name" to "Now", "provider" to "brouter", "profile" to "OFFROAD", "avoid_tolls" to true, "curvy" to true), routing.all.toMap())
    }

    @Test
    fun `values of the wrong kind in a damaged file count as not set`() {
        val prefs = HashMap<String, FakePrefs>()
        val context = object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs.getOrPut(name) { FakePrefs() }
        }
        val bad = mapOf(
            "ui" to mapOf("hidePois" to "yes", "mapScale" to 0f, "labelScale" to Float.NaN, "nightMode" to true, "mapPoiCategories" to 3, "accentName" to 1L, "autoZoom" to true),
            "tracks" to mapOf("sort_by_date" to "yes"), "routing" to mapOf("profile" to 1, "avoid_tolls" to "no"),
        )
        SettingsBackup.apply(bad) { context.getSharedPreferences(it, Context.MODE_PRIVATE) }
        val s = Settings(context)
        assertEquals(listOf<Any>(false, 0.5f, 1f, NightMode.OFF, true), listOf(s.hidePois, s.mapScale, s.labelScale, s.nightMode, s.autoZoom))
        assertEquals(emptyMap<String, Any?>(), prefs.getValue("tracks").all.toMap() + prefs.getValue("routing").all.toMap())
    }
}
