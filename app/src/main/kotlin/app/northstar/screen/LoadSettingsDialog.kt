package app.northstar.screen

import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.northstar.core.units
import app.northstar.download.DownloadHub
import app.northstar.recording.TrackRecorder
import app.northstar.settings.SettingsBackup
import app.northstar.settings.SettingsFile
import app.northstar.settings.SettingsSync
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The sync folder just chosen holds settings of another device or of an older version: asked once. */
@Composable
internal fun LoadSettingsDialog(found: SettingsFile.Found, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ToolDialog("Use these settings?", onDismiss, maxWidth = 520.dp) {
        ToolHint("The sync folder holds ${found.name}, saved ${savedTime(found.modifiedMs)}. “Use them” replaces the settings of this device, not its trips and its fuel level, and restarts Northstar.")
        Answers("Keep mine", onDismiss, "Use them") { onDismiss(); if (SettingsSync.take(context.applicationContext, found)) restartWithSettings(context) }
    }
}

/** "Load settings" in the settings, after the file was picked: a wrong tap would replace every setting. */
@Composable
internal fun LoadPickedDialog(file: SettingsBackup.Picked, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ToolDialog("Load these settings?", onDismiss, maxWidth = 520.dp) {
        ToolHint(file.name + (file.savedMs?.let { ", saved ${savedTime(it)}" } ?: ""))
        ToolHint("They replace all settings of this device, then Northstar restarts. Trip 1, Trip 2 and the fuel level stay as they are.")
        Answers("Cancel", onDismiss, "Load") {
            onDismiss()
            runCatching { SettingsBackup.load(context, file.bytes) }
                .onSuccess { Toast.makeText(context, "$it settings loaded – Northstar restarts", Toast.LENGTH_LONG).show(); SettingsBackup.restart(context) }
                .onFailure { Toast.makeText(context, "Not loaded: the settings could not be saved", Toast.LENGTH_LONG).show() }
        }
    }
}

/**
 * First start without a sync folder: asked once, after Android's own questions ([onChoose] opens the folder picker). Later
 * it is on the GPX page, and Settings › System says that nothing is saved.
 */
@Composable
internal fun SyncFolderQuestion(noFolder: Boolean, onChoose: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var open by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(noFolder) {
        if (!noFolder || SettingsSync.folderAsked(context)) { open = false; return@LaunchedEffect }
        // In front for a while: no permission dialog any more
        var inFront = 0
        while (inFront < 3) { delay(700); if (lifecycle.currentState == Lifecycle.State.RESUMED) inFront++ else inFront = 0 }
        open = true
    }
    if (!open) return
    val answered = { open = false; SettingsSync.setFolderAsked(context) }
    ToolDialog("Choose a sync folder?", answered, maxWidth = 520.dp) {
        ToolHint("Northstar saves your settings (incl. API key) and recordings there and reads tracks and POIs from it. After a reinstall your settings come back from this folder.")
        ToolHint("Create a folder “northstar” in the next window, or choose one that a sync app connects to Google Drive. You can also do this later on the GPX page.")
        Answers("Later", answered, "Choose folder") { answered(); onChoose() }
    }
}

/** "1 Jan 2027, 11:52". */
internal fun savedTime(ms: Long) = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(ms)) + ", " + units.clock(ms)

/** The file put aside by [SettingsSync] is read with the restart. Not while a download or a recording would be cut off: then at the next start. */
internal fun restartWithSettings(context: Context) {
    if (DownloadHub.jobs.value.any { it.active } || TrackRecorder.stats.value != null) {
        Toast.makeText(context, "Settings found in the sync folder – read at the next start of Northstar", Toast.LENGTH_LONG).show()
        return
    }
    Toast.makeText(context, "Settings found in the sync folder – Northstar restarts", Toast.LENGTH_LONG).show()
    SettingsBackup.restart(context)
}

/**
 * At every start: the settings file in the sync folder ([SettingsSync.atStart]). A newer one is read with a restart right
 * away, but only while the rider has just opened Northstar and looks at it; else it is read at the next start.
 */
@Composable
internal fun SettingsSyncAtStart() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        val restart = withContext(Dispatchers.IO) { SettingsSync.atStart(context.applicationContext) }
        val justOpened = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() < JUST_OPENED_MS
        if (restart && justOpened && lifecycle.currentState == Lifecycle.State.RESUMED) restartWithSettings(context)
    }
}

private const val JUST_OPENED_MS = 20_000L
