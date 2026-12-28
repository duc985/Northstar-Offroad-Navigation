package app.northstar.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Every button of Northstar in the look of the dashboard buttons ([depth]: raised, or flat/glass if chosen in the
 * settings). Same names and parameters as the Material buttons, so a file only swaps its import
 * (androidx.compose.material3.Button → app.northstar.ui.Button).
 */

/** A main action: filled with the accent color (or [colors]). */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = RaisedButton(onClick, modifier, enabled, shape, colors.containerColor, colors.contentColor, contentPadding, content)

/** A secondary action: dark raised button. */
@Composable
fun FilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = RaisedButton(onClick, modifier, enabled, shape, colors?.containerColor ?: SecondaryColor, colors?.contentColor ?: Color.White, contentPadding, content)

/** Same look as [FilledTonalButton] (no outlined buttons any more – every button stands out the same way). */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = FilledTonalButton(onClick, modifier, enabled, shape, colors, border, contentPadding, content)

/** Dialog actions, "Reset …" links: a raised button too, its text in the accent color (or [colors]). */
@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: ButtonColors? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = RaisedButton(
    onClick, modifier, enabled, shape,
    colors?.containerColor?.takeIf { it.alpha > 0f } ?: SecondaryColor,
    colors?.contentColor ?: accentColors.ink, contentPadding, content,
)

/** A choice of a row (sort, section, filter): raised, the [selected] one tinted with an edge in the accent color. A text too long for one line makes it higher. */
@Composable
fun RaisedChip(text: String, selected: Boolean, modifier: Modifier = Modifier, height: Dp = 44.dp, side: Dp = 16.dp, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Box(
        modifier.heightIn(min = height).buttonFace(CircleShape, SecondaryColor, focused, selected).clip(CircleShape)
            .clickable(touch, frameAround(CircleShape), role = Role.Button, onClick = onClick).padding(horizontal = side, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            color = if (focused) FocusInk else Color.White, textAlign = TextAlign.Center,
        )
    }
}

/**
 * On/off switch in the same look: the track pressed into the surface, the knob raised above it. [onCheckedChange]
 * null = the surrounding tile handles the tap (as with the Material switch).
 */
@Composable
fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x by animateDpAsState(if (checked) 24.dp else 4.dp, label = "switch")
    val track = if (checked) MaterialTheme.colorScheme.primary else NorthstarColors.Night
    val knob = if (checked) Color.White else Color(0xFF8A9AA2)
    val click = if (onCheckedChange != null) Modifier.toggleable(checked, enabled, Role.Switch) { onCheckedChange(it) } else Modifier
    Box(
        modifier.then(click).alpha(if (enabled) 1f else 0.4f).width(52.dp).height(32.dp)
            .depth(CircleShape, track, pressed = true),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(24.dp).depth(CircleShape, knob, null))
    }
}

/** Fill of the dark buttons: the dashboard buttons' color. */
private val SecondaryColor = NorthstarColors.Tile

@Composable
private fun RaisedButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    shape: Shape,
    container: Color,
    content: Color,
    padding: PaddingValues,
    inner: @Composable RowScope.() -> Unit,
) {
    // A see-through container (e.g. Material text-button colors passed in) would leave only the text: use the dark fill
    val fill = if (container.alpha == 0f) SecondaryColor else container
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Row(
        modifier.defaultMinSize(minWidth = 58.dp, minHeight = 40.dp).alpha(if (enabled) 1f else 0.45f)
            .buttonFace(shape, fill, focused).clip(shape)
            .clickable(touch, frameAround(shape), enabled = enabled, role = Role.Button, onClick = onClick).padding(padding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (focused) FocusInk else content) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), content = { inner() })
        }
    }
}
