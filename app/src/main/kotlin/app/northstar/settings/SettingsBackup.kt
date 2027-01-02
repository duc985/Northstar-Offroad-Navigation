package app.northstar.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.edit
import app.northstar.core.camera.PairedCamera
import app.northstar.core.settings.AutoSettings
import org.json.JSONArray
import org.json.JSONObject

/**
 * Settings as a file and back (no Play Store: survives an uninstall or a differently signed APK), see [SettingsSync]: the settings
 * of the app and the modules – including the GraphHopper API key – as JSON.
 * Not saved: maps, tracks, folders and files the rider picked (Android needs a new permission after a reinstall anyway), the
 * apps dashboard's widget (its id is only valid in this installation; the favorite apps are saved), positions. What stays
 * out on purpose is listed with its reason in SettingsBackupCoverageTest, which fails for a setting nobody decided about.
 * A loaded file is untrusted: only the known settings files, only simple values, size-limited.
 */
object SettingsBackup {
    private val PREFS = listOf("ui", "graphhopper", "routing", "fuel", "trips", "modules", "remote", "group", "camera", "phone", "publiclands", "overlays", "dashApps", "tracks")
    /** Files that also hold other things than settings: only these keys (the followed and hidden tracks and the navigation under way with its destination stay out). */
    private val ONLY = mapOf(
        "tracks" to mapOf("sort_by_date" to Boolean::class),
        "routing" to mapOf("profile" to String::class, "avoid_motorways" to Boolean::class, "avoid_tolls" to Boolean::class, "avoid_bad_ways" to Boolean::class, "curvy" to Boolean::class),
    )
    /**
     * Settings files with single values that belong to this device and moment: the place the map opens at (where the rider
     * was), and the own elevation folder (without its permission the downloaded elevation data would be ignored).
     */
    private val LEFT_OUT = mapOf("ui" to setOf("lastLat", "lastLon", "lastZoom", "demFolder"))
    /** The value [key] of the settings file [name] is saved and loaded. */
    internal fun wanted(name: String, key: String) = name in PREFS && (ONLY[name]?.containsKey(key) ?: (key !in LEFT_OUT[name].orEmpty()))
    /** The other files are read with [app.northstar.module.settingsPrefs], where a value of the wrong kind does no harm. */
    private fun fits(name: String, key: String, v: Any) = ONLY[name]?.get(key)?.isInstance(v) ?: true
    internal const val MAX_BYTES = 256 * 1024

    /** All settings as the text of a settings file. */
    fun text(context: Context): String {
        val root = JSONObject().put("format", "northstar-settings").put("version", 1).put("installation", SettingsFile.installation(context)).put("device", Build.MODEL)
        for ((name, values) in collect { context.getSharedPreferences(it, Context.MODE_PRIVATE) }) {
            val o = JSONObject()
            for ((k, v) in values) {
                val e = when (v) {
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                if (e != null) o.put(k, e)
            }
            root.put(name, o)
        }
        return root.toString(2)
    }

    /** Counted while riding, no settings: a file never sets them back. */
    internal fun counted(name: String, key: String) = name == "trips" || name == "fuel" && key in COUNTED
    private val COUNTED = setOf("sinceRefuelKm", "todayKm", "day")

    /** Tells whether a setting has changed; what is counted while riding doesn't matter, nor the batteries of the cameras. */
    fun fingerprint(context: Context): String = AutoSettings.fingerprint(
        collect { context.getSharedPreferences(it, Context.MODE_PRIVATE) }.mapValues { (name, v) ->
            v.filterKeys { !counted(name, it) }.mapValues { (k, x) -> if (name == "camera" && k == "cameras" && x is String) PairedCamera.store(PairedCamera.parse(x).map { it.copy(battery = null) }) else x }
        },
    )

    /** Calls [onChange] for every setting that changes, as long as the returned listeners are kept. */
    internal fun watch(context: Context, onChange: () -> Unit): List<Any> = PREFS.map { name ->
        SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == null || wanted(name, key) && !counted(name, key)) onChange() }
            .also { context.getSharedPreferences(name, Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(it) }
    }

    /** What goes into the file: settings file → its values. */
    internal fun collect(prefs: (String) -> SharedPreferences): Map<String, Map<String, Any>> = PREFS.associateWith { name ->
        buildMap { for ((k, v) in prefs(name).all) if (v != null && wanted(name, k)) put(k, v) }
    }

    /** A file the rider picked, found good; [savedMs] null = where it lies doesn't say. */
    class Picked internal constructor(val name: String, val savedMs: Long?, internal val bytes: ByteArray)

    /** Reads and checks the file, changes nothing yet. Throws if it can't be read or is no Northstar settings file. Background thread. */
    fun pick(context: Context, uri: Uri): Picked {
        val bytes = context.contentResolver.openInputStream(uri)!!.use { inp ->
            val b = inp.readNBytesCompat(MAX_BYTES + 1)
            require(b.size <= MAX_BYTES) { "file too large" }
            b
        }
        parse(bytes)
        val about = runCatching { // not every app that offers files knows both
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                fun column(name: String) = c.getColumnIndex(name).takeIf { it >= 0 && !c.isNull(it) }
                if (!c.moveToFirst()) null else column(OpenableColumns.DISPLAY_NAME)?.let(c::getString) to column(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let(c::getLong)
            }
        }.getOrNull()
        return Picked(about?.first ?: uri.lastPathSegment.orEmpty().substringAfterLast('/'), about?.second?.takeIf { it > 0 }, bytes)
    }

    /** A whole settings file by its look: one that was cut off has no end. What is in it, [load] checks. */
    internal fun isComplete(bytes: ByteArray): Boolean = String(bytes).trim().let { it.startsWith("{") && it.endsWith("\n}") && "\"northstar-settings\"" in it }

    /**
     * Loads the file; returns the number of values taken over. Throws if it is no Northstar settings file. A setting that
     * is not in the file had its default when it was saved and gets it back. What is counted while riding stays as it is.
     */
    internal fun load(context: Context, bytes: ByteArray): Int = apply(parse(bytes)) { context.getSharedPreferences(it, Context.MODE_PRIVATE) }

    private fun parse(bytes: ByteArray): Map<String, Map<String, Any>> {
        require(bytes.size <= MAX_BYTES) { "file too large" }
        val root = JSONObject(String(bytes))
        require(root.optString("format") == "northstar-settings") { "no Northstar settings file" }
        val files = LinkedHashMap<String, Map<String, Any>>() // read completely first: a broken file changes nothing
        for (name in PREFS) {
            val o = root.optJSONObject(name) ?: continue // saved by a version without it: stays as it is
            files[name] = buildMap {
                for (k in o.keys()) {
                    val e = o.optJSONObject(k) ?: continue
                    when (e.optString("t")) {
                        "b" -> put(k, e.getBoolean("v"))
                        "i" -> put(k, e.getInt("v"))
                        "l" -> put(k, e.getLong("v"))
                        "f" -> put(k, e.getDouble("v").toFloat())
                        "s" -> put(k, e.getString("v"))
                        "ss" -> { val a = e.getJSONArray("v"); put(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                    }
                }
            }
        }
        return files
    }

    internal fun apply(files: Map<String, Map<String, Any>>, prefs: (String) -> SharedPreferences): Int {
        var n = 0
        for ((name, values) in files) {
            fun takes(key: String) = wanted(name, key) && !counted(name, key)
            val p = prefs(name)
            val old = p.all.keys.filter { takes(it) && it !in values }
            p.edit(commit = true) {
                for (k in old) remove(k)
                for ((k, v) in values) {
                    if (!takes(k) || !fits(name, k, v)) continue
                    when (v) {
                        is Boolean -> putBoolean(k, v)
                        is Int -> putInt(k, v)
                        is Long -> putLong(k, v)
                        is Float -> putFloat(k, v)
                        is String -> putString(k, v)
                        is Set<*> -> putStringSet(k, v.map { it.toString() }.toSet())
                        else -> continue
                    }
                    n++
                }
            }
        }
        if ("modules" in files) keepRecording(prefs)
        return n
    }

    /**
     * A ride is being recorded: it goes on after the restart, also if the file says that recording is off. Otherwise it would
     * stop without a word, and the GPX page would not show the unfinished file either.
     */
    private fun keepRecording(prefs: (String) -> SharedPreferences) {
        if (prefs("recording").contains("file")) prefs("modules").edit(commit = true) { putBoolean("recording", true) }
    }

    /** Restarts the app so every part (modules included) reads the loaded settings. */
    fun restart(context: Context) {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        context.startActivity(Intent.makeRestartActivityTask(intent.component))
        Runtime.getRuntime().exit(0)
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val r = read(buf, 0, minOf(buf.size, max - out.size()))
            if (r < 0) break
            out.write(buf, 0, r)
        }
        return out.toByteArray()
    }
}
