package app.northstar.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.northstar.screen.savedTime
import app.northstar.settings.SettingsBackup
import app.northstar.settings.SettingsFile
import app.northstar.settings.SettingsSync

/** The settings file: saved and read by itself in the sync folder ([SettingsSync]), another file by hand. [onTracks]: the GPX page, where that folder is chosen. */
@Composable
internal fun BackupRows(onTracks: () -> Unit) {
    val context = LocalContext.current
    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_LONG).show()
    val saves by SettingsSync.saves.collectAsState()
    val problem by SettingsSync.problem.collectAsState()
    val file = remember(saves) { SettingsFile(context.applicationContext) }
    var on by remember { mutableStateOf(SettingsSync.isOn(context)) }
    val hasFolder = remember(file) { file.hasFolder }
    if (hasFolder && (problem != SettingsSync.Problem.NO_FOLDER || !on)) {
        val saved = remember(file) { file.savedAtMs }
        ToggleTile(
            NorthstarIcons.Settings, "Auto-save settings",
            when {
                !on -> "Off: after a reinstall the settings would be gone"
                saved == 0L -> "After every change, to ${file.folderName}/${file.name} (incl. API key)"
                else -> "Saved ${savedTime(saved)} to ${file.folderName}/${file.name} (incl. API key)"
            },
            on, Modifier.fillMaxWidth(),
            legend = problem?.takeIf { on }?.let { { Text("Not saved: the file could not be written. Is the storage full?", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) } },
        ) { on = it; SettingsSync.setOn(context, it) }
    } else LinkRow(
        NorthstarIcons.Settings, "Settings are not backed up",
        if (file.folderName != null) "The sync folder ${file.folderName} can’t be found. Tap here, then on the red line to choose it again" else "Choose a sync folder on the GPX page: then they are kept for a reinstall",
        onTracks,
    )
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { SettingsBackup.load(context, uri) }
            .onSuccess { toast("$it settings loaded – Northstar restarts"); SettingsBackup.restart(context) }
            .onFailure { toast("Not loaded: ${it.message?.take(60)}") }
    }
    LinkRow(NorthstarIcons.Settings, "Load settings", "From a file you choose, then restart. Also sets Trip 1, Trip 2 and the fuel back") { load.launch(arrayOf("application/json", "*/*")) }
}
