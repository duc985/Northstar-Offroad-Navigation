package app.northstar.settings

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
    fun `the tracks file keeps what is no setting`() {
        val tracks = FakePrefs().apply { edit().putString("followed", "a.gpx").putBoolean("sort_by_date", true).apply() }
        assertEquals(0, SettingsBackup.apply(mapOf("tracks" to mapOf("followed" to "b.gpx"))) { tracks })
        assertEquals(mapOf<String, Any?>("followed" to "a.gpx"), tracks.all.toMap())
    }
}
