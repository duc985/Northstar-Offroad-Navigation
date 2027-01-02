package app.northstar.settings

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import app.northstar.core.settings.AutoSettings
import app.northstar.core.settings.AutoSettings.InStep
import app.northstar.core.settings.AutoSettings.Step
import app.northstar.gpx.GpxRepository
import app.northstar.gpx.SyncFolder

/**
 * This installation's settings file in the sync folder ([SettingsSync] writes and reads it). Devices and test apps can share
 * the folder: each has a file of its own, with the device's name for the rider and the installation for Northstar.
 */
class SettingsFile internal constructor(private val context: Context, private val folder: SyncFolder, private val me: String) {
    constructor(context: Context) : this(context, SyncFolder(context, GpxRepository(context)), installation(context))

    /** A settings file in the sync folder; [own]: this installation wrote it, maybe before it was installed anew. */
    class Found internal constructor(val name: String, val modifiedMs: Long, val own: Boolean, internal val bytes: ByteArray)

    private val prefs = context.getSharedPreferences("settingsFile", Context.MODE_PRIVATE)

    /** A sync folder was chosen, and Northstar may still write there. */
    val hasFolder: Boolean get() = folder.usable
    /** The folder is there right now ([SyncFolder.reachable]). Background thread. */
    internal val folderReachable: Boolean get() = folder.reachable
    /** The folder's name, also when the access to it is gone; null = none was chosen. */
    val folderName: String? get() = folder.label

    /** "northstar-settings Nor7 3f2a.json"; two devices of the same kind differ at the end. */
    val name: String by lazy {
        val app = if (context.packageName == APP_ID) "" else runCatching { context.applicationInfo.loadLabel(context.packageManager).toString() }.getOrDefault("Test")
        val who = listOf(app, Build.MODEL.orEmpty()).map { s -> s.filter { it.isLetterOrDigit() || it in " -_" }.trim().take(30) }.filter { it.isNotEmpty() }
        (listOf("northstar-settings") + who + me.take(4)).joinToString(" ") + ".json"
    }

    /** For the same model with the same four characters at the end: all of them. */
    private val longName get() = name.replace(" ${me.take(4)}.json", " $me.json")

    /** When settings and file were last the same; null = never since Northstar was installed. */
    internal val last: InStep? get() = prefs.getString(KEY_SETTINGS, null)?.let { InStep(it, prefs.getString(KEY_FILE, null), prefs.getLong(KEY_FILE_AT, 0)) }
    /** When the file was last written, 0 = never. */
    val savedAtMs: Long get() = prefs.getLong(KEY_SAVED_AT, 0)

    internal fun inStep(settings: String, file: ByteArray, atMs: Long) = prefs.edit(commit = true) {
        putString(KEY_SETTINGS, settings); putString(KEY_FILE, AutoSettings.digest(file)); putLong(KEY_FILE_AT, atMs)
    }

    /** Writes [text], the settings with the fingerprint [settings], over the old file. Throws on failure; the file then has its old content. */
    fun save(text: String, settings: String) {
        val bytes = text.toByteArray()
        val taken = files { it == name }.firstOrNull()?.let { writerOf(it.bytes) }?.let { it != me } == true
        // Ended right after writing the first time, Northstar must know at the next start that this file is not one from before
        if (last == null) prefs.edit(commit = true) { putString(KEY_FIRST, AutoSettings.digest(bytes)) }
        inStep(settings, bytes, folder.put(if (taken) longName else name, bytes))
        prefs.edit { putLong(KEY_SAVED_AT, System.currentTimeMillis()) }
    }

    private fun files(wanted: (String) -> Boolean) = folder.filesBeside(SettingsBackup.MAX_BYTES, wanted)

    /**
     * The newest complete settings file in the sync folder ([onlyOwn]: of this installation), null without one. Also
     * "northstar-settings (2).json" of versions up to 0.7.6.1, which don't say who wrote them. Background thread.
     */
    fun newest(onlyOwn: Boolean = false): Found? = runCatching {
        files(NAMES::matches).filter { AutoSettings.isWhole(it.bytes) }.map { Found(it.name, it.modifiedMs, writerOf(it.bytes) == me, it.bytes) }.firstOrNull { it.own || !onlyOwn }
    }.onFailure { Log.w(TAG, "looking for a settings file failed", it) }.getOrNull()

    /** This installation has never saved, but the folder holds this device's file from before. Background thread. */
    internal fun fromBefore(): Found? =
        if (last == null) newest(onlyOwn = true)?.takeIf { AutoSettings.digest(it.bytes) != prefs.getString(KEY_FIRST, null) } else null

    /** What is due at the start of the app with the settings [now] ([AutoSettings.atStart]), and the file to read for [Step.LOAD] or to ask about for [Step.ASK]. Background thread. */
    internal fun atStart(now: String): Pair<Step, Found?> {
        val own = if (last == null) fromBefore() else newest(onlyOwn = true)
        val damaged = damaged()
        val step = AutoSettings.atStart(last, now, own?.let { AutoSettings.digest(it.bytes) }, own?.modifiedMs ?: 0, damaged)
        if (damaged) Log.i(TAG, "the settings file is not whole: $step")
        return step to own
    }

    /** This installation's file is there, but not whole: Northstar was ended, or the tablet lost its power, while it was written. */
    private fun damaged(): Boolean = runCatching { files { it == name || it == longName }.any { !AutoSettings.isWhole(it.bytes) && writerOf(it.bytes).let { by -> by == null || by == me } } }.getOrDefault(false)

    internal companion object {
        /** Who writes: the same after a reinstall on this device, another one for every device and app. Says nothing about the device. */
        @SuppressLint("HardwareIds") // Android's id for this app on this device, only as a digest
        fun installation(context: Context): String =
            AutoSettings.digest("${Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)} ${context.packageName}".toByteArray()).take(16)

        private fun writerOf(file: ByteArray): String? = WRITER.find(String(file))?.groupValues?.get(1)

        private const val TAG = "SettingsFile"
        private const val APP_ID = "io.github.duc985.northstar"
        private const val KEY_SETTINGS = "settings"
        private const val KEY_FILE = "file"
        private const val KEY_FIRST = "first"
        private const val KEY_FILE_AT = "fileAt"
        private const val KEY_SAVED_AT = "savedAt"
        private val WRITER = Regex(""""installation": ?"([0-9a-f]{16})"""")
        private val NAMES = Regex("""northstar-settings[^/]*\.json""", RegexOption.IGNORE_CASE)
    }
}
