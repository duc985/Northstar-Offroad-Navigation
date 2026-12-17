package app.northstar.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.northstar.core.gpx.PoiKind
import app.northstar.core.gpx.PoiSymbols
import app.northstar.core.gpx.Waypoint
import app.northstar.map.PoiIcons

/** Name of a symbol as shown to the rider. */
internal val PoiKind.label: String get() = name.lowercase().replaceFirstChar(Char::uppercase)

/** Name and symbol of a POI, with all symbols of the settings to choose from; Save hands over the changed POI. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PoiEditDialog(w: Waypoint, color: Int, onDismiss: () -> Unit, onSave: (Waypoint) -> Unit) {
    var name by rememberSaveable { mutableStateOf(w.name.orEmpty()) }
    val before = remember(w) { PoiSymbols.kind(w.sym) }
    var kind by rememberSaveable { mutableStateOf(before) }
    val icons = remember(color) { PoiIcons().let { p -> PoiKind.entries.associateWith { p.androidBitmap(it, color, 96).asImageBitmap() } } }
    // An unchanged symbol keeps what the file says (other apps know more symbols than these)
    val changed = w.copy(name = name.trim().ifEmpty { w.name }, sym = if (kind == before) w.sym else PoiSymbols.symOf(kind))
    val focus = LocalFocusManager.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Buttons at the top: the keyboard never covers them
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Edit POI", style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text("Cancel") }
                    Button(onClick = { onSave(changed) }, enabled = changed != w, modifier = Modifier.height(48.dp)) { Text("Save") }
                }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    OutlinedTextField(
                        name, { name = it.take(80) }, singleLine = true, label = { Text("Name") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in PoiKind.entries) {
                            val selected = k == kind
                            val shape = RoundedCornerShape(14.dp)
                            Column(
                                Modifier.width(79.dp).clip(shape)
                                    .background(if (selected) accentColors.soft else MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
                                    .selectable(selected, role = Role.RadioButton) { kind = k }.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Image(icons.getValue(k), null, Modifier.size(40.dp))
                                Text(k.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
