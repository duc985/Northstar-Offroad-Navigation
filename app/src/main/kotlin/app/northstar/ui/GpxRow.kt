package app.northstar.ui

import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Below this card width the buttons go into their own row under the name. */
private val NARROW_ROW = 480.dp

/**
 * A card of the GPX page – the same for tracks, POI files and single POIs: picture, name and details, buttons on the
 * right (on a narrow card in a row below the name), [below] what opens under it. [active] highlights the followed track.
 */
@Composable
internal fun GpxRow(
    title: String,
    details: String?,
    onClick: () -> Unit,
    picture: @Composable () -> Unit,
    active: Boolean = false,
    more: @Composable ColumnScope.() -> Unit = {},
    buttons: @Composable RowScope.() -> Unit,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().clip(TileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (active) Modifier.background(Brush.horizontalGradient(listOf(accentColors.soft, Color.Transparent))) else Modifier)
            .border(if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else tileBorder(), TileShape),
    ) {
        // Narrow (phone in portrait): name on top over the full width, the buttons in their own row below it –
        // side by side the buttons left no room for the name and pushed the last one ("Start") off the card
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < NARROW_ROW
            Column {
                Row(
                    Modifier.fillMaxWidth().buttonsInside().clickable(onClick = onClick)
                        .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = if (narrow) 2.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    picture()
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (!details.isNullOrBlank()) Text(
                            details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        more()
                    }
                    if (!narrow) buttons()
                }
                if (narrow) Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = buttons,
                )
            }
        }
        below()
    }
}

/** The dark square at the start of a [GpxRow] for a symbol; [onClick]: it is a button of its own. */
@Composable
internal fun PictureBox(onClick: (() -> Unit)? = null, label: String? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.size(48.dp).clip(shape).background(NorthstarColors.Night).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = label, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The bin was tapped: delete [name]? (Cancel / Delete in red). [question] says it better where [name] alone would mislead. */
@Composable
internal fun DeleteQuestion(asked: Boolean, frame: QuestionFrame, name: String, onClose: () -> Unit, question: String = "Delete “$name”?", onDelete: () -> Unit) {
    // In the last row of the list the question would open below the edge of the screen
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(asked) { if (asked) { delay(350); view.bringIntoView() } }
    AnimatedVisibility(asked, Modifier.bringIntoViewRequester(view)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(question, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose, modifier = Modifier.height(48.dp).focusRequester(frame.no)) { Text("Cancel") }
            DangerButton("Delete", onClick = onDelete)
        }
    }
}
