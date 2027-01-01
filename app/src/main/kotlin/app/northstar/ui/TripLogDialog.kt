package app.northstar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.northstar.core.TripHistory
import app.northstar.core.units
import app.northstar.fuel.TripLog
import app.northstar.screen.ToolDialog
import app.northstar.screen.ToolHint
import app.northstar.screen.shareText

/** Starts and resets of Trip 1 and Trip 2, the newest first; a trip that went back without a reset in yellow. */
@Composable
internal fun TripLogDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val entries by TripLog.entries.collectAsState()
    val lines = entries.mapIndexed { i, e -> TripHistory.text(e, entries.getOrNull(i - 1), units) to TripHistory.lost(entries.getOrNull(i - 1), e) }.reversed()
    ToolDialog("Trip history", onDismiss, scroll = false) {
        ToolHint("The values at each start and every reset. Stays on this device until you share it.")
        if (lines.isEmpty()) Text("Nothing yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(lines) { _, (text, lost) ->
                Text(whole(text), style = MaterialTheme.typography.bodyMedium, color = if (lost) NorthstarColors.Warn else MaterialTheme.colorScheme.onSurface)
            }
        }
        if (lines.isNotEmpty()) Button(onClick = { shareText(context, lines.joinToString("\n") { it.first }, "Share trip history") }, modifier = Modifier.heightIn(min = 56.dp).padding(top = 4.dp)) { Text("Share") }
    }
}

/** "Trip 1 4.2 km" stays on one line. */
private fun whole(text: String) = TRIP.replace(text) { it.value.replace(' ', '\u00A0') }
private val TRIP = Regex("Trip \\d (was )?[\\d.,]+ \\w+")
