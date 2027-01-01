package app.northstar.fuel

import android.content.Context
import app.northstar.core.TripHistory
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The trip meters' history ([TripHistory]) in the app's private storage: shown in Settings › System, never sent, not in the settings file. */
internal object TripLog {
    private val _entries = MutableStateFlow<List<TripHistory.Entry>>(emptyList())
    /** Oldest first. */
    val entries: StateFlow<List<TripHistory.Entry>> = _entries.asStateFlow()
    /** One after the other, off the main thread: writing waits for the disk. */
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "trip-log").apply { isDaemon = true } }
    @Volatile private var history: TripHistory? = null

    /** Size of the file Android keeps the trips in; before they are read, because reading can already replace it. */
    fun savedBytes(context: Context): Long = runCatching { File(context.filesDir.parentFile, "shared_prefs/trips.xml").length() }.getOrDefault(-1)

    fun open(context: Context) { history = TripHistory(File(context.filesDir, "trips/history.txt")) }

    /** A full or broken storage must never disturb the trips themselves. */
    fun add(e: TripHistory.Entry) {
        val h = history ?: return
        writer.execute { runCatching { h.add(e) }; runCatching { _entries.value = h.entries() } }
    }

    /** The app is about to restart: waits for what is still to be written. */
    fun finish() { runCatching { writer.submit {}.get(2, java.util.concurrent.TimeUnit.SECONDS) } }
}
