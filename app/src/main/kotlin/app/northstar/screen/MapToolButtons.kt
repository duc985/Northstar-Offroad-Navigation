package app.northstar.screen

import androidx.compose.foundation.layout.fillMaxWidth
import app.northstar.ui.depth
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.frameAround

// GPX, search and map theme are buttons in the dock (MapOverlays.kt); this file keeps their shared dialog frame.

/**
 * Dialog frame of the map tools (search, map theme): title, close button, content. The title row with the close
 * button always stays visible; on a short screen (phone in portrait or landscape, keyboard open) the content below
 * it gets the remaining height and scrolls. Content with its own scrolling list passes [scroll] = false and gives
 * that list `Modifier.weight(1f, fill = false)` so it shrinks instead of pushing the frame off the screen.
 */
@Composable
internal fun ToolDialog(
    title: String, onDismiss: () -> Unit, scroll: Boolean = true, maxWidth: Dp? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    // Own width instead of the platform dialog width: that one is too narrow on some 7" tablets (chips cut off)
    Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.92f).then(if (maxWidth != null) Modifier.wrapContentWidth().widthIn(max = maxWidth).fillMaxWidth() else Modifier.widthIn(max = 640.dp)).padding(vertical = 12.dp), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(null, frameAround(CircleShape), role = Role.Button, onClickLabel = "Close", onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) { Icon(NorthstarIcons.Close, "Close") }
                }
                val body = Modifier.weight(1f, fill = false)
                Column(
                    if (scroll) body.verticalScroll(rememberScrollState()) else body,
                    verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
                )
            }
        }
    }
}

@Composable
internal fun ToolHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
