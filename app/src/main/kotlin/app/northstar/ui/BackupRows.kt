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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.northstar.screen.LoadPickedDialog
import app.northstar.screen.savedTime
import app.northstar.settings.SettingsBackup
import app.northstar.settings.SettingsFile
import app.northstar.settings.SettingsSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException

/** The settings file: saved and read by itself in the sync folder ([SettingsSync]), another file by hand. [onTracks]: the GPX page, where that folder is chosen. */
@Composable
internal fun BackupRows(onTracks: () -> Unit) {
    val context = LocalContext.current
    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_LONG).show()
    val saves by SettingsSync.saves.collectAsState()
    val problem by SettingsSync.problem.collectAsState()
    val unanswered by SettingsSync.unanswered.collectAsState()
    val file = remember(saves) { SettingsFile(context.applicationContext) }
    var on by remember { mutableStateOf(SettingsSync.isOn(context)) }
    val hasFolder = remember(file) { file.hasFolder }
    if (hasFolder && (problem != SettingsSync.Problem.NO_FOLDER || !on)) {
        val saved = remember(file) { file.savedAtMs }
        ToggleTile(
            NorthstarIcons.Settings, "Auto-save settings",
            when {
                !on -> "Off: after a reinstall the settings would be gone"
                unanswered -> "Not saved yet: at its next start Northstar asks whether to use the settings from before, in ${file.folderName}"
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
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<SettingsBackup.Picked?>(null) }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // Away from the main thread: a file in Google Drive comes over the network
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { SettingsBackup.pick(context, uri) } }
                .onSuccess { picked = it }
                .onFailure { toast(if (it is JSONException || it is IllegalArgumentException) "Not loaded: this is no Northstar settings file" else "Not loaded: the file could not be read") }
        }
    }
    val waiting by SettingsSync.waiting.collectAsState()
    LinkRow(
        NorthstarIcons.Settings, "Load settings",
        if (waiting) "The chosen settings are read at the next start of Northstar. Changes made until then are replaced" else "From a file you choose. Trips and fuel level stay as they are",
    ) { load.launch(arrayOf("application/json", "*/*")) }
    picked?.let { LoadPickedDialog(it) { picked = null } }
}
