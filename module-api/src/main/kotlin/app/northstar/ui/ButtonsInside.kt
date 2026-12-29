package app.northstar.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Before the click of a row that holds more buttons (a line of the GPX page: the bin, the eye, "Start"). Compose moves
 * the focus only between neighbours, never into a focused button – the remote's frame would never get to them. So right
 * goes from the row to its first button, left from the first button back to the row, right ends at the last one; up and down go on to the next row.
 */
@Composable
fun Modifier.buttonsInside(): Modifier {
    val focus = LocalFocusManager.current
    var onRow by remember { mutableStateOf(false) }
    var inside by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { onRow = it.isFocused; inside = it.hasFocus && !it.isFocused }
        .focusProperties { onExit = { if (inside && (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right)) cancelFocusChange() } }
        .onKeyEvent {
            if (it.type != KeyEventType.KeyDown) false
            else when (it.key) {
                Key.DirectionRight -> onRow && focus.moveFocus(FocusDirection.Enter)
                Key.DirectionLeft -> inside && (focus.moveFocus(FocusDirection.Left) || focus.moveFocus(FocusDirection.Exit))
                else -> false
            }
        }
}
