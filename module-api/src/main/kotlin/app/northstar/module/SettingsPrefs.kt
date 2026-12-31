package app.northstar.module

import android.content.Context
import android.content.SharedPreferences

/**
 * Settings files that can come from a loaded settings file, which may be damaged: a value of another kind than expected
 * counts as not set. Android throws there, and at the start of the app that would be a crash at every start.
 */
fun Context.settingsPrefs(name: String): SharedPreferences = LenientPrefs(getSharedPreferences(name, Context.MODE_PRIVATE))

internal class LenientPrefs(private val prefs: SharedPreferences) : SharedPreferences by prefs {
    override fun getString(key: String, defValue: String?) = read(defValue) { prefs.getString(key, defValue) }
    override fun getStringSet(key: String, defValues: Set<String>?) = read(defValues) { prefs.getStringSet(key, defValues) }
    override fun getInt(key: String, defValue: Int) = read(defValue) { prefs.getInt(key, defValue) }
    override fun getLong(key: String, defValue: Long) = read(defValue) { prefs.getLong(key, defValue) }
    override fun getFloat(key: String, defValue: Float) = read(defValue) { prefs.getFloat(key, defValue).takeIf { it.isFinite() } ?: defValue }
    override fun getBoolean(key: String, defValue: Boolean) = read(defValue) { prefs.getBoolean(key, defValue) }

    private inline fun <T> read(default: T, get: () -> T): T = try { get() } catch (_: ClassCastException) { default }
}
