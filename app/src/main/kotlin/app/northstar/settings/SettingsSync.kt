package app.northstar.settings

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import androidx.core.content.edit
import app.northstar.core.settings.AutoSettings
import app.northstar.core.settings.AutoSettings.Step
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Keeps the settings file in the sync folder up to date by itself: written a few seconds after a setting has changed, read
 * at every start ([AutoSettings] decides). The folder can be slow, so the start never waits for it: a file to take over is
 * put aside ([INCOMING]) and read at the next start of the app's process, before anything else has read the settings.
 * Distances counted while riding (trips, tank) are never set back by a file.
 */
@SuppressLint("StaticFieldLeak") // application context only
object SettingsSync {
    private const val PREFS = "settingsFile"
    private const val TAG = "SettingsSync"
    private const val INCOMING = "settings-incoming.json"
    private const val KEY_AUTO = "auto"
    private const val KEY_ASKED = "folderAsked"
    private const val SAVE_AFTER_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    /**
     * Android holds these listeners only weakly. Nobody reads this field, so without [Keep] the optimizer of a release takes it
     * out: the listeners are gone with the next garbage collection, and no change is saved (tools/optimized-test.py).
     */
    @Keep private var listeners: List<Any> = emptyList()
    private var job: Job? = null
    @Volatile private var checked = false

    /** The folder is gone or out of reach; or it is there, but the file could not be written. */
    enum class Problem { NO_FOLDER, NOT_WRITTEN }

    private val _problem = MutableStateFlow<Problem?>(null)
    /** Why the last save didn't work, null = it did. Tried again with the next change and at the next start. */
    val problem: StateFlow<Problem?> = _problem
    private val _saves = MutableStateFlow(0)
    /** Counts the saves, so that the settings page shows the new time. */
    val saves: StateFlow<Int> = _saves

    private val _waiting = MutableStateFlow(false)
    /** A file is put aside and will be read at the next start. Until then nothing is saved: it would be written over. */
    val waiting: StateFlow<Boolean> = _waiting

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isOn(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO, true)
    fun setOn(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean(KEY_AUTO, on) }
        val app = context.applicationContext
        if (on) scope.launch { save(app) }
    }

    /** The question for a sync folder at the first start was answered, whatever the answer: it doesn't come again. */
    fun folderAsked(context: Context): Boolean = prefs(context).getBoolean(KEY_ASKED, false)
    fun setFolderAsked(context: Context) = prefs(context).edit { putBoolean(KEY_ASKED, true) }

    /** First thing at the start of the app: takes over the file put aside. A broken one changes nothing and is not tried again. */
    fun takeIncoming(context: Context) {
        val f = File(context.filesDir, INCOMING)
        if (!f.exists()) return
        runCatching {
            val bytes = f.readBytes()
            f.delete()
            SettingsBackup.load(context, bytes)
            val file = SettingsFile(context)
            // The settings of another device ([take]) are not in this one's file yet: then they are saved as a change
            file.last?.takeIf { it.file == AutoSettings.digest(bytes) }?.let { file.inStep(SettingsBackup.fingerprint(context), bytes, it.fileAtMs) }
        }.onFailure { f.delete(); Log.w(TAG, "the settings file could not be read", it) }
    }

    /** From now on every change is saved. Main thread. */
    fun init(context: Context) {
        listeners = SettingsBackup.watch(context) { saveSoon(context) }
    }

    private fun saveSoon(context: Context) {
        job?.cancel()
        job = scope.launch { delay(SAVE_AFTER_MS); saveChanges(context) }
    }

    /** Northstar leaves the screen ("Exit", home, another app) and may be ended any moment: a change still waiting is saved now. */
    fun leaving(context: Context) {
        if (job?.isActive != true) return
        job?.cancel()
        val app = context.applicationContext
        job = scope.launch { saveChanges(app) }
    }

    /** Before the first check after the install nothing is written: this device's file from before could still be in the folder. */
    private fun saveChanges(context: Context) {
        val last = SettingsFile(context).last ?: return
        if (SettingsBackup.fingerprint(context) != last.settings) save(context)
    }

    @Synchronized
    private fun save(context: Context) {
        val file = SettingsFile(context)
        // A file is waiting to be read at the next start: it must not be written over before
        if (!isOn(context) || !file.hasFolder || File(context.filesDir, INCOMING).exists()) return
        // The fingerprint first: what changes in between is saved the next time
        val now = SettingsBackup.fingerprint(context)
        runCatching { file.save(SettingsBackup.text(context), now) }
            .onSuccess { _problem.value = null; _saves.value++ }
            .onFailure { Log.w(TAG, "settings not saved", it); _problem.value = if (file.folderReachable) Problem.NOT_WRITTEN else Problem.NO_FOLDER }
    }

    /** Once per start, from the screen: saves or puts a newer file aside; true = Northstar has to start anew to read it. Background thread. */
    fun atStart(context: Context): Boolean {
        if (checked) return false
        checked = true
        val file = SettingsFile(context)
        if (!isOn(context) || !file.hasFolder) return false
        val own = file.newest(onlyOwn = true)
        return when (AutoSettings.atStart(file.last, SettingsBackup.fingerprint(context), own?.let { AutoSettings.digest(it.bytes) }, own?.modifiedMs ?: 0)) {
            Step.NOTHING -> false
            Step.SAVE -> { save(context); false }
            Step.LOAD -> putAside(context, own!!.bytes) && seen(context, file, own)
        }
    }

    /** What the sync folder just chosen holds. */
    sealed interface Chosen {
        data object Nothing : Chosen
        /** This device's own file from before a reinstall: read with the restart that is due now. */
        data object Restart : Chosen
        /** Files of other devices or of older versions, which don't say whose they are, or the own one, but this installation has been set up since: the rider decides. */
        class Ask(val found: SettingsFile.Found) : Chosen
    }

    fun folderChosen(context: Context): Chosen {
        if (!isOn(context)) return Chosen.Nothing
        val file = SettingsFile(context)
        val isNew = file.last == null
        val own = if (isNew) file.newest(onlyOwn = true) else null
        // A file the rider has picked already waits for the restart: not replaced unasked
        if (own != null && !waiting.value && justInstalled(context) && putAside(context, own.bytes) && seen(context, file, own)) return Chosen.Restart
        val other = own ?: if (isNew && !wasUpdated(context)) file.newest() else null
        save(context)
        return if (other != null) Chosen.Ask(other) else Chosen.Nothing
    }

    /** Northstar was here before this version: it has settings of its own, nothing to ask. */
    private fun wasUpdated(context: Context) = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime } }.getOrDefault(false)
    private fun justInstalled(context: Context) = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).let { AutoSettings.justInstalled(it.firstInstallTime, it.lastUpdateTime, System.currentTimeMillis()) } }.getOrDefault(false)

    /** The rider wants the settings of [found]; true = Northstar has to start anew to read them. */
    fun take(context: Context, found: SettingsFile.Found): Boolean = putAside(context, found.bytes)
    /** The same for a file the rider picked ("Load settings"). */
    fun take(context: Context, picked: SettingsBackup.Picked): Boolean = putAside(context, picked.bytes)

    /** The own file [found] is known from now on: if it turns out to be broken, it is not read at every start. */
    private fun seen(context: Context, file: SettingsFile, found: SettingsFile.Found): Boolean {
        file.inStep(SettingsBackup.fingerprint(context), found.bytes, found.modifiedMs)
        return true
    }

    private fun putAside(context: Context, bytes: ByteArray): Boolean = runCatching {
        val f = File(context.filesDir, INCOMING)
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(bytes)
        check(tmp.renameTo(f)) { "cannot write $INCOMING" }
        _waiting.value = true
    }.onFailure { Log.w(TAG, "settings file not put aside", it) }.isSuccess
}
