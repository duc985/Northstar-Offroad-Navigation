package app.northstar.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp

/**
 * A subfolder of the sync folder's tracks/ or poi/ (e.g. one per day) on the GPX page: its name and how much is in it,
 * the eye shows/hides all of it at once, + / − (or a tap on the row) opens and closes it. [active]: the followed
 * track is in it.
 */
@Composable
internal fun FolderRow(
    name: String,
    details: String,
    open: Boolean,
    visibility: ToggleableState,
    onVisible: () -> Unit,
    active: Boolean = false,
    onOpen: () -> Unit,
) {
    GpxRow(
        name, details, onClick = onOpen, active = active,
        picture = {
            PictureBox {
                Icon(
                    NorthstarIcons.Folder, null, Modifier.size(24.dp),
                    tint = if (visibility != ToggleableState.Off) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        buttons = {
            VisibilityButton(visibility, onVisible)
            IconButton(onClick = onOpen) {
                Icon(if (open) NorthstarIcons.Remove else NorthstarIcons.Add, if (open) "Close the folder" else "Open the folder")
            }
        },
    )
}

/** Eye state for [shown] of [total] things. */
internal fun visibilityOf(shown: Int, total: Int): ToggleableState = when (shown) {
    0 -> ToggleableState.Off
    total -> ToggleableState.On
    else -> ToggleableState.Indeterminate
}

/** The files of an opened folder: indented, a line on the left ties them to the folder. */
internal fun Modifier.inFolder(line: Color): Modifier =
    padding(start = 20.dp).drawBehind { drawLine(line, Offset(0f, -10.dp.toPx()), Offset(0f, size.height), 2.dp.toPx()) }.padding(start = 12.dp)
