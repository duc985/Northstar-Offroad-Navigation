package app.northstar.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Settings to a file and back (no Play Store: survives an uninstall or a differently signed APK). Saves the settings
 * of the app and the modules – including the GraphHopper API key – as JSON, e.g. into the Northstar folder.
 * Not saved: maps, tracks, the sync folder (Android needs a new folder permission after a reinstall anyway), the
 * apps dashboard's widget (its id is only valid in this installation; the favorite apps are saved).
 * A loaded file is untrusted: only the known settings files, only simple values, size-limited.
 */
object SettingsBackup {
    const val FILE_NAME = "northstar-settings.json"
    private val PREFS = listOf("ui", "graphhopper", "routing", "fuel", "trips", "modules", "remote", "group", "publiclands", "overlays", "dashApps", "tracks")
    /** Files that also hold other things than settings: only these keys (the followed and hidden tracks stay out). */
    private val ONLY = mapOf("tracks" to setOf("sort_by_date"))
    private fun wanted(name: String, key: String) = ONLY[name]?.contains(key) ?: true
    private const val MAX_BYTES = 256 * 1024

    fun save(context: Context, uri: Uri) {
        val root = JSONObject().put("format", "northstar-settings").put("version", 1)
        for (name in PREFS) {
            val o = JSONObject()
            for ((k, v) in context.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
                if (!wanted(name, k)) continue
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
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(root.toString(2).toByteArray()) }
    }

    /** Loads the file; returns the number of values taken over. Throws if it is no Northstar settings file. */
    fun load(context: Context, uri: Uri): Int {
        val bytes = context.contentResolver.openInputStream(uri)!!.use { inp ->
            val b = inp.readNBytesCompat(MAX_BYTES + 1)
            require(b.size <= MAX_BYTES) { "file too large" }
            b
        }
        val root = JSONObject(String(bytes))
        require(root.optString("format") == "northstar-settings") { "no Northstar settings file" }
        var n = 0
        for (name in PREFS) {
            val o = root.optJSONObject(name) ?: continue
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit(commit = true) {
                for (k in o.keys()) {
                    val e = o.optJSONObject(k)?.takeIf { wanted(name, k) } ?: continue
                    val taken = when (e.optString("t")) {
                        "b" -> { putBoolean(k, e.getBoolean("v")); true }
                        "i" -> { putInt(k, e.getInt("v")); true }
                        "l" -> { putLong(k, e.getLong("v")); true }
                        "f" -> { putFloat(k, e.getDouble("v").toFloat()); true }
                        "s" -> { putString(k, e.getString("v")); true }
                        "ss" -> { val a = e.getJSONArray("v"); putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()); true }
                        else -> false
                    }
                    if (taken) n++
                }
            }
        }
        return n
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
