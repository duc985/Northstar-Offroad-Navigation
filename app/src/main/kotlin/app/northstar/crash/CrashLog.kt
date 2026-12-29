package app.northstar.crash

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import app.northstar.BuildConfig
import app.northstar.core.crash.CrashInfo
import app.northstar.core.crash.CrashReport
import app.northstar.core.crash.CrashStore
import app.northstar.modules.Modules
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Crash reports that stay on the device: a crash writes a text file into the app's private storage, the next start offers
 * it (screen/MapOverlays.kt, Settings › System), and only the rider can pass it on. Nothing is sent by itself. What may be
 * in it: [CrashReport].
 */
object CrashLog {
    private val _report = MutableStateFlow<String?>(null)
    /** Text of the stored reports, null = no crash. */
    val report: StateFlow<String?> = _report

    private val _unseen = MutableStateFlow(false)
    /** The rider hasn't been told about the newest crash yet. */
    val unseen: StateFlow<Boolean> = _unseen

    private var store: CrashStore? = null

    /** First thing at the app's start: also a crash of the start itself is written down. */
    fun install(context: Context) {
        val app = context.applicationContext
        val android = Thread.getDefaultUncaughtExceptionHandler()
        val crashing = AtomicBoolean(false)
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // A second thread crashing meanwhile must not disturb the first report
            if (crashing.compareAndSet(false, true)) runCatching {
                val now = System.currentTimeMillis()
                store(app).save(CrashReport.text(info(t, now), e), now)
            }
            // Android goes on as without us: closes the app, "Northstar keeps stopping" …
            android?.uncaughtException(t, e)
        }
    }

    /** Looks for reports of earlier crashes. Only when the device is unlocked. */
    fun load(context: Context) {
        val s = store(context.applicationContext)
        thread(name = "crash-report") { runCatching { _report.value = s.text(); _unseen.value = _report.value != null && s.unseen() } }
    }

    fun markSeen() {
        _unseen.value = false
        runCatching { store?.markSeen() }
    }

    fun delete() {
        _unseen.value = false
        _report.value = null
        runCatching { store?.clear() }
    }

    private fun store(app: Context): CrashStore = store ?: CrashStore(File(app.filesDir, "crash")).also { store = it }

    private fun info(thread: Thread, now: Long): CrashInfo {
        val rt = Runtime.getRuntime()
        return CrashInfo(
            version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})",
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            timeMs = now,
            runningMs = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime(),
            memoryUsedMb = (rt.totalMemory() - rt.freeMemory()) shr 20,
            memoryMaxMb = rt.maxMemory() shr 20,
            thread = thread.name,
            functions = runCatching { Modules.enabled.value.map { it.id } }.getOrDefault(emptyList()),
        )
    }
}
