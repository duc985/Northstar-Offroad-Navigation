package app.northstar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.northstar.module.ModuleAttention
import app.northstar.module.NorthstarModule
import kotlinx.coroutines.delay

/**
 * What a switched-on module still needs ([NorthstarModule.attention]), asked again every second – the rider comes back
 * from Android's settings. Red text with its button under the switch.
 */
@Composable
internal fun rememberAttention(m: NorthstarModule, on: Boolean): ModuleAttention? {
    var attention by remember(m) { mutableStateOf<ModuleAttention?>(null) }
    LaunchedEffect(m, on) {
        while (on) { attention = runCatching { m.attention() }.getOrNull(); delay(1000) }
        attention = null
    }
    return attention
}

@Composable
internal fun ModuleAttentionRow(a: ModuleAttention) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(a.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        Button(onClick = a.onAction) { Text(a.action) }
    }
}

/** Right after switching a module on: what it still needs, with its button. */
@Composable
internal fun ModuleAttentionDialog(m: NorthstarModule, a: ModuleAttention, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(m.title) },
        text = { Text(a.text) },
        confirmButton = { TextButton(onClick = { onDismiss(); a.onAction() }) { Text(a.action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Later") } },
    )
}
