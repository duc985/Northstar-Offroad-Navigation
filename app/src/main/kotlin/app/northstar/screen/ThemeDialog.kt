package app.northstar.screen

import app.northstar.map.ThemeId
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.northstar.map.MapTheme
import app.northstar.map.ThemeFiles
import app.northstar.settings.Settings
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Map theme: Elevate styles, the Mapsforge themes and imported ones; choosing one reloads the map. */
@Composable
internal fun ThemeDialog(settings: Settings, onReload: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = settings.mapTheme
    var imported by remember { mutableStateOf(ThemeFiles.imported(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    fun choose(id: String) {
        if (id != current) { settings.mapTheme = id; onReload() }
        onDismiss()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            message = "Importing …"
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
            val result = withContext(Dispatchers.IO) { ThemeFiles.import(context, uri, name) }
            result.onSuccess { imported = ThemeFiles.imported(context); message = "Imported – tap it to use it" }
                .onFailure { message = it.message ?: "Not a map theme" }
        }
    }
    ToolDialog("Map theme", onDismiss, scroll = false) {
        LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.55f).dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(MapTheme.entries) { t -> ThemeRow(t.title, t.note, t.name == MapTheme.of(current).name && !ThemeId.isImported(current)) { choose(t.name) } }
            items(imported) { id ->
                ThemeRow(ThemeId.title(id), "Imported", id == current, onDelete = {
                    ThemeFiles.delete(context, id)
                    imported = ThemeFiles.imported(context)
                    if (id == current) choose(MapTheme.OFFROAD.name)
                }) { choose(id) }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                .clickable { pick.launch(arrayOf("application/zip", "application/octet-stream")) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NorthstarIcons.Add, null)
            Column(Modifier.padding(start = 12.dp)) {
                Text("Import theme (.zip)", style = MaterialTheme.typography.titleMedium)
                Text(message ?: "A Mapsforge theme, e.g. Gravelate or Voluntary", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ToolHint("Elevate by Tobias Kühn (openandromaps.org), Mapsforge themes from the Mapsforge project")
    }
}

@Composable
private fun ThemeRow(title: String, note: String, selected: Boolean, onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onDelete != null) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Remove theme", onClick = onDelete), contentAlignment = Alignment.Center) {
                Icon(NorthstarIcons.Close, "Remove theme", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
