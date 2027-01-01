package app.northstar.settings

import app.northstar.core.search.MapPoiCategory
import app.northstar.testing.FakeContext
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.reflect.Method
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Every setting is in the settings file, or is left out on purpose. A new one fails here until somebody has decided: add its
 * preferences file to SettingsBackup, or name it below with the reason.
 */
class SettingsBackupCoverageTest {
    @TempDir lateinit var tmp: File

    /** Preferences files that stay out of the settings file, and why. */
    private val leftOut = mapOf(
        "maps" to "files picked on this device: the permission doesn't move with them",
        "sync_folder" to "folder permission of this device, and what was synced with it",
        "settingsFile" to "which file on this device is written",
        "downloads" to "state of the maps on this device",
        "device" to "what this device can't do (turning the screen)",
        "dashWidget" to "the widget's id is only valid in this installation",
        "cameraState" to "this installation's name at the cameras, and what records right now",
        "phoneDevice" to "the phone paired with this device",
        "recording" to "the recording under way",
        "recording_lengths" to "computed from the recordings",
        "destination" to "a place, not a setting",
        "trackDetour" to "the trip under way",
        "waitingRoute" to "the trip under way",
        "lastFix" to "a position",
        "import" to "the last file received",
    )

    /** Values that stay out although others of their preferences file are saved, and why. */
    private val leftOutKeys = mapOf(
        "ui" to mapOf("lastLat" to "a position", "lastLon" to "a position", "lastZoom" to "belongs to it", "demFolder" to "folder permission of this device"),
        "tracks" to mapOf(
            "hidden" to "belongs to the tracks, which are not in the file", "removed_parts" to "likewise", "colors" to "likewise", "color_slots" to "likewise",
            "active" to "the trip under way", "reversed" to "likewise",
        ),
        "routing" to listOf("dest_name", "dest_kind", "dest_lat", "dest_lon", "provider", "route_profile", "then_key", "then_reversed", "then_along", "blocked", "left_at", "chosen")
            .associateWith { "the navigation under way" },
    )

    private class Source(val file: File) {
        val text = file.readText()
        private val constants = Regex("""const val (\w+) = "([^"]*)"""").findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
        /** The text behind [arg]: a literal, or a constant of this file; null = neither. */
        fun value(arg: String): String? = if (arg.startsWith('"')) arg.trim('"') else constants[arg.substringAfterLast('.')]
    }

    /** All Kotlin sources that end up in the app. */
    private val sources = (listOf(File("src/main"), File("../module-api/src/main")) + File("../modules").listFiles()!!.map { File(it, "src/main") })
        .flatMap { d -> d.walkTopDown().filter { it.extension == "kt" && it.name != "SettingsBackup.kt" && it.name != "SettingsPrefs.kt" } }.map(::Source)

    private val opened = Regex("""(settingsPrefs|getSharedPreferences)\(([^,)]+)""")
    private val constantElsewhere = mapOf("WaitingRoute.PREFS" to "waitingRoute")

    @Test
    fun `every preferences file is in the settings file or left out for a reason`() {
        val seen = HashSet<String>()
        for (s in sources) for (m in opened.findAll(s.text)) {
            val (how, arg) = m.destructured
            val name = s.value(arg.trim()) ?: constantElsewhere[arg.trim()]
            assertTrue(name != null, "${s.file.name}: which preferences file is $arg? Give its name as a text or a constant in the same file")
            seen += name
            val saved = name in saved()
            assertNotEquals(saved, name in leftOut, "${s.file.name}: the preferences file \"$name\" is neither in SettingsBackup nor left out here for a reason (or both)")
            if (how == "settingsPrefs") assertTrue(saved, "${s.file.name}: \"$name\" is read as a settings file, but not saved")
        }
        assertTrue(seen.size > 20 && seen.containsAll(saved()), "found only $seen")
    }

    @Test
    fun `every value of a partly saved file is saved or left out for a reason`() {
        val writes = Regex("""\bput(?:Boolean|Int|Long|String|Float|StringSet)\(("[^"$]*"|[A-Z_]+),""")
        for ((name, file) in mapOf("ui" to "Settings.kt", "tracks" to "GpxRepository.kt", "routing" to "RouteNavigator.kt")) {
            val s = sources.single { it.file.name == file }
            val keys = writes.findAll(s.text).map { m -> checkNotNull(s.value(m.groupValues[1])) { "$file: ${m.value}" } }.toSet()
            assertTrue(keys.size >= 6, "$file: found only $keys")
            // The list of tracks also moves the track of the navigation under way when a file is renamed
            for (k in keys - (if (name == "tracks") setOf("then_key") else emptySet())) assertNotEquals(SettingsBackup.wanted(name, k), k in leftOutKeys.getValue(name), "$file: \"$k\" is neither saved nor left out here for a reason (or both)")
        }
    }

    /** Changes every setting of the app, saves, loads on a fresh device: all are back except those left out. */
    @Test
    fun `every setting of the app comes back`() {
        // Only one of these two can be on, so each is left out once
        for (off in listOf("OverviewMap", "ElevationCard")) everySettingComesBack(off)
    }

    private fun everySettingComesBack(off: String) {
        val here = FakeContext(File(tmp, "$off a")); val there = FakeContext(File(tmp, "$off b"))
        val s = Settings(here); val fresh = Settings(there)
        val all = Settings::class.java.methods.filter { it.name.startsWith("set") && it.parameterCount == 1 && it.name != "setDemFolder" }.map(::Property)
            .also { l -> assertTrue(l.any { it.name == off }) }.filter { it.name != off }
        assertTrue(all.size > 44, "only ${all.size} settings")
        for (p in all) p.set(s, other(p.name, p.get(s)))
        s.saveLastPosition(46.0, -30.0, 12)

        val file = SettingsBackup.collect { here.getSharedPreferences(it, 0) }
        SettingsBackup.apply(file) { there.getSharedPreferences(it, 0) }
        val loaded = Settings(there)
        for (p in all) {
            assertNotEquals(p.get(fresh), p.get(loaded), "${p.name} is still at its default")
            assertEquals(p.get(s), p.get(loaded), p.name)
        }
        assertEquals(null, loaded.lastPosition())
    }

    @Test
    fun `where the map was and the own elevation folder neither come from an old file nor go by loading`() {
        val c = FakeContext(tmp)
        c.getSharedPreferences("ui", 0).edit().putFloat("lastLat", 1f).putString("demFolder", "content://here").putBoolean("autoZoom", true).apply()
        SettingsBackup.apply(mapOf("ui" to mapOf("lastLat" to 46f, "lastLon" to 14f, "demFolder" to "content://gone", "trackUp" to false))) { c.getSharedPreferences(it, 0) }
        assertEquals(mapOf<String, Any?>("lastLat" to 1f, "demFolder" to "content://here", "trackUp" to false), c.getSharedPreferences("ui", 0).all.toMap())
    }

    private class Property(private val setter: Method) {
        val name = setter.name.removePrefix("set")
        private val getter: Method = Settings::class.java.getMethod("get$name")
        fun get(s: Settings): Any? = getter.invoke(s)
        fun set(s: Settings, v: Any) { setter.invoke(s, v) }
    }

    @Test
    fun `a file never sets back what is counted while riding`() {
        val c = FakeContext(tmp)
        c.getSharedPreferences("trips", 0).edit().putFloat("trip1Km", 120f).apply()
        c.getSharedPreferences("fuel", 0).edit().putFloat("sinceRefuelKm", 200f).putFloat("tankL", 15f).apply()
        val file = mapOf("trips" to mapOf("trip1Km" to 5f, "trip2Km" to 6f), "fuel" to mapOf("sinceRefuelKm" to 1f, "day" to "2026-12-28", "tankL" to 18f))
        SettingsBackup.apply(file) { c.getSharedPreferences(it, 0) }
        assertEquals(mapOf<String, Any?>("trip1Km" to 120f), c.getSharedPreferences("trips", 0).all.toMap())
        assertEquals(mapOf<String, Any?>("sinceRefuelKm" to 200f, "tankL" to 18f), c.getSharedPreferences("fuel", 0).all.toMap())
    }

    @Test
    fun `a camera's battery is no change of a setting`() {
        val c = FakeContext(tmp)
        fun print(line: String): String { c.getSharedPreferences("camera", 0).edit().putString("cameras", line).apply(); return SettingsBackup.fingerprint(c) }
        val full = print("X5 ABC\tAA:BB:CC:DD:EE:FF\tX5\t1\t90")
        assertEquals(full, print("X5 ABC\tAA:BB:CC:DD:EE:FF\tX5\t1\t89"))
        assertTrue(full != print("X5 ABC\tAA:BB:CC:DD:EE:FF\tLeft\t1\t90"))
    }

    private fun saved() = SettingsBackup.collect { app.northstar.testing.FakePrefs() }.keys

    /** Another valid value than [v]. */
    private fun other(name: String, v: Any?): Any = when (v) {
        is Boolean -> !v
        is Int -> v + 1
        is Float -> v / 2 + 0.3f
        is Enum<*> -> v.declaringJavaClass.enumConstants!!.first { it != v }
        is Set<*> -> MapPoiCategory.entries.toSet() - v.first() as MapPoiCategory
        is String -> "$v x"
        null -> "AA:BB"
        else -> error("$name: how to change a ${v.javaClass.simpleName}? Add it here")
    }
}
