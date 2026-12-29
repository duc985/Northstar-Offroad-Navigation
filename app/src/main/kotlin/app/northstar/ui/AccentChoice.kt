package app.northstar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Accent color of the app: each choice with its color, the current one framed in it. */
@Composable
internal fun AccentChoice(selected: NorthstarAccent, onSelect: (NorthstarAccent) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Text("Accent color", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (a in NorthstarAccent.entries) {
                val on = a == selected
                Surface(
                    selected = on, onClick = { if (!on) onSelect(a) }, shape = CircleShape, modifier = Modifier.height(48.dp).framedOnFocus(CircleShape),
                    color = if (on) a.colors.soft else MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = if (on) BorderStroke(2.dp, a.colors.accent) else tileBorder(),
                ) {
                    Row(Modifier.padding(start = 12.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(24.dp).background(a.colors.accent, CircleShape))
                        Text(a.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
        Text(
            "Menu, buttons and the cards on the map", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
    }
}
