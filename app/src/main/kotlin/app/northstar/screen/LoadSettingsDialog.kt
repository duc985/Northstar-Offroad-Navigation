package app.northstar.screen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import app.northstar.core.settings.RestartHold
import app.northstar.core.units
import app.northstar.download.DownloadHub
import app.northstar.modules.Modules
import app.northstar.settings.SettingsBackup
import app.northstar.settings.SettingsFile
import app.northstar.settings.SettingsSync
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The sync folder holds settings of another device or of an older version: asked once. This device's from before this installation: until the rider has answered. */
@Composable
internal fun LoadSettingsDialog(found: SettingsFile.Found) {
    val context = LocalContext.current.applicationContext
    ToolDialog("Use these settings?", SettingsSync::later, maxWidth = 520.dp) {
        ToolHint("The sync folder holds ${found.name}, saved ${savedTime(found.modifiedMs)}. “Use them” replaces the settings of this device, not its trips and its fuel level.")
        if (found.own) ToolHint("“Keep mine” writes the settings of now over that file.")
        RestartHint()
        Answers("Keep mine", { SettingsSync.keepMine(context) }, "Use them") { if (SettingsSync.take(context, found)) restartWithSettings(context) }
    }
}

/** "Load settings" in the settings, after the file was picked: a wrong tap would replace every setting. */
@Composable
internal fun LoadPickedDialog(file: SettingsBackup.Picked, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ToolDialog("Load these settings?", onDismiss, maxWidth = 520.dp) {
        ToolHint(file.name + (file.savedMs?.let { ", saved ${savedTime(it)}" } ?: ""))
        ToolHint("They replace all settings of this device. Trip 1, Trip 2 and the fuel level stay as they are.")
        RestartHint()
        Answers("Cancel", onDismiss, "Load") {
            onDismiss()
            if (SettingsSync.take(context.applicationContext, file)) restartWithSettings(context, "Settings loaded")
            else Toast.makeText(context, "Not loaded: the settings could not be saved", Toast.LENGTH_LONG).show()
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

/** What a restart would cut off now: "A download is running"; null = nothing. */
private fun restartHold(): String? =
    RestartHold.reason(listOfNotNull(RestartHold.DOWNLOAD.takeIf { DownloadHub.jobs.value.any { it.active } }) + Modules.running())

/** Says before the answer whether Northstar restarts now; a download may end while the question is open. */
@Composable
private fun RestartHint() {
    val hold by produceState(restartHold()) { while (true) { delay(1_000); value = restartHold() } }
    ToolHint(hold?.let { "$it: Northstar doesn’t restart now but reads the settings at its next start. What you change until then is replaced too." } ?: "Northstar restarts right away.")
}

/** The file put aside by [SettingsSync] is read with the restart. Not while that would cut something off: then at the next start. */
internal fun restartWithSettings(context: Context, what: String = "Settings found in the sync folder") {
    val hold = restartHold()
    Toast.makeText(context, if (hold != null) "$hold. The settings are read at the next start of Northstar" else "$what – Northstar restarts", Toast.LENGTH_LONG).show()
    if (hold == null) SettingsBackup.restart(context)
}

/**
 * At every start: the settings file in the sync folder ([SettingsSync.atStart]). A newer one is read with a restart right
 * away, but only while the rider has just opened Northstar and looks at it; else it is read at the next start.
 * After "Exit" Android often keeps the process: opened again, Northstar reads a file still waiting with a restart too.
 */
@Composable
internal fun SettingsSyncAtStart() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Survives turning the screen and a screen Android has closed in the background: neither is a new start
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val newStart = !opened
        opened = true
        // Opened with a file to import: a restart would lose it
        val withFile = (context as? Activity)?.intent?.action.let { it == Intent.ACTION_VIEW || it == Intent.ACTION_SEND }
        if (SettingsSync.waiting.value) {
            if (newStart && !withFile) lifecycle.withResumed { restartWithSettings(context) }
            return@LaunchedEffect
        }
        val restart = withContext(Dispatchers.IO) { SettingsSync.atStart(context.applicationContext) }
        val justOpened = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() < JUST_OPENED_MS
        if (restart && justOpened && !withFile && lifecycle.currentState == Lifecycle.State.RESUMED) restartWithSettings(context)
    }
}

private const val JUST_OPENED_MS = 20_000L
