package app.northstar.remote

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import app.northstar.ui.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.northstar.ui.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.northstar.core.remote.RemoteButton
import app.northstar.core.remote.RemoteKeyMap
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SectionTitle
import app.northstar.ui.Tile
import app.northstar.ui.ToggleGrid
import kotlinx.coroutines.delay

/** How long the rider has to press the button to learn. */
private const val LEARN_MS = 15_000L

private class KeyRow(val button: RemoteButton, val title: String, val note: String)

private val ROWS = listOf(
    KeyRow(RemoteButton.ZOOM_IN, "Zoom in", "Hold: keeps zooming"),
    KeyRow(RemoteButton.ZOOM_OUT, "Zoom out", "Hold: keeps zooming"),
    KeyRow(RemoteButton.UP, "Up", "Moves the map or the frame"),
    KeyRow(RemoteButton.DOWN, "Down", "Moves the map or the frame"),
    KeyRow(RemoteButton.LEFT, "Left", "Moves the map or the frame"),
    KeyRow(RemoteButton.RIGHT, "Right", "Moves the map or the frame"),
    KeyRow(RemoteButton.A, "Select", "Map: back to your position · hold: menu mode"),
    KeyRow(RemoteButton.B, "Back", "Map: track-up ↔ north-up · hold: waypoint"),
)

/** The movements of the BMW Wonder Wheel, taught like the buttons of a remote (core WheelInput.keyOf). */
private val WHEEL_ROWS = listOf(
    KeyRow(RemoteButton.UP, "Turn up", "Zoom in · previous button"),
    KeyRow(RemoteButton.DOWN, "Turn down", "Zoom out · next button"),
    KeyRow(RemoteButton.LEFT, "Push left", "Shows the frame · back"),
    KeyRow(RemoteButton.RIGHT, "Push right", "Track-up ↔ north-up · presses the button"),
    KeyRow(RemoteButton.B, "Hold left", "Back to the app before · back"),
    KeyRow(RemoteButton.A, "Hold right", "Back to your position · presses the button"),
)

private val EXTRA_ROWS = listOf(
    KeyRow(RemoteButton.NEXT, "Next button", "Moves the frame, starts menu mode"),
    KeyRow(RemoteButton.PREVIOUS, "Previous button", "Moves the frame, starts menu mode"),
    KeyRow(RemoteButton.CENTER, "To my position", "Map moved: menu for the crosshair point"),
    KeyRow(RemoteButton.TRACK_UP, "Track-up ↔ north-up", "Turns the map"),
    KeyRow(RemoteButton.WAYPOINT, "Waypoint", "Saves your position into “My POIs”"),
)

private fun titleOf(button: RemoteButton, wheel: Boolean): String = ((if (wheel) WHEEL_ROWS else ROWS) + EXTRA_ROWS).firstOrNull { it.button == button }?.title ?: button.name

/** The functions of the remote with their keys: a tap on one, then a press on the remote, assigns that key. */
@Composable
internal fun KeyList(wheel: Boolean) {
    val keys by RemoteModule.keys.collectAsState()
    val learning by RemoteModule.learning.collectAsState()
    val refused by RemoteModule.refused.collectAsState()
    val moved by RemoteModule.moved.collectAsState()
    val focus = remember { FocusRequester() }
    DisposableEffect(Unit) { onDispose { RemoteModule.learn(null) } }
    LaunchedEffect(learning) {
        if (learning == null) return@LaunchedEffect
        runCatching { focus.requestFocus() }
        delay(LEARN_MS)
        RemoteModule.learn(null)
    }
    BackHandler(enabled = learning != null) { RemoteModule.learn(null) }
    // Landscape: the activity hands every key to the module. In the portrait sheet (a window of its own) the keys
    // come in here while this list has the focus.
    Column(
        Modifier.focusRequester(focus)
            .onPreviewKeyEvent { e -> learning != null && RemoteModule.onKey(e.nativeKeyEvent.keyCode, e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) }
            .focusable(enabled = learning != null),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (wheel) Hint("A movement does nothing or the wrong thing? Tap it here, then make the movement on the bike. Turn slowly while teaching.")
        else Hint("Set up for the DMD Remote 2. Another remote: tap a function, then press the button on the remote that should do it.")
        refused?.let { Text("“${keyName(it)}” belongs to Android and can't be used.", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 6.dp)) }
        moved?.let { m ->
            val from = titleOf(m.takenFrom ?: return@let, wheel)
            Text(
                m.given?.let { "That key was “$from” – the two swapped: “$from” now has ${keyName(it)}." }
                    ?: "That key was “$from” – teach “$from” a new one.",
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        KeyGrid(if (wheel) WHEEL_ROWS else ROWS, keys, learning)
        if (!wheel) {
            SectionTitle("More functions")
            Hint("For remotes without a joystick: “Next button” moves the yellow frame from button to button, “Select” presses the framed one.")
            KeyGrid(EXTRA_ROWS, keys, learning)
        }
        if (keys.learned.isNotEmpty()) TextButton(onClick = { RemoteModule.resetKeys() }) { Text(if (wheel) "Reset all keys to the WunderLINQ" else "Reset all keys to the DMD Remote 2") }
    }
}

@Composable
private fun KeyGrid(rows: List<KeyRow>, keys: RemoteKeyMap, learning: RemoteButton?) {
    ToggleGrid(*rows.map<KeyRow, @Composable (Modifier) -> Unit> { row -> { m -> KeyTile(row, keys, learning == row.button, m) } }.toTypedArray())
}

@Composable
private fun KeyTile(row: KeyRow, keys: RemoteKeyMap, learning: Boolean, modifier: Modifier) {
    val wheel by RemoteModule.wheel.collectAsState()
    val learned = keys.learnedKey(row.button)
    val default = keys.defaultKeys(row.button).firstOrNull()
    Tile(modifier, on = learning, onClick = { RemoteModule.learn(if (learning) null else row.button) }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(row.title, style = MaterialTheme.typography.titleMedium)
                Text(row.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                when {
                    learning -> "Press a button …"
                    learned != null -> keyName(learned)
                    default != null -> if (wheel) keyName(default).replace("Joystick", "Arrow") else "DMD · ${keyName(default)}"
                    else -> "Not set"
                },
                style = MaterialTheme.typography.labelLarge, fontWeight = if (learned != null || learning) FontWeight.Bold else FontWeight.Medium,
                color = if (learned != null || learning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (learned != null && !learning) IconButton(onClick = { RemoteModule.forget(row.button) }) { Icon(NorthstarIcons.Close, "Remove the key of ${row.title}") }
        }
    }
}

/** "KEYCODE_DPAD_UP" → "Joystick up", "KEYCODE_F6" → "F6", codes without a name → "Key 300". */
internal fun keyName(code: Int): String {
    val name = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
    if (name.isEmpty() || name.all(Char::isDigit)) return "Key $code"
    return name.replace("DPAD_", "JOYSTICK_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}
