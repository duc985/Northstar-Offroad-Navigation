package app.northstar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The three faces of a button: dark, selected (tinted, with an edge in the rider's accent color) and, under the frame of the
// handlebar remote, white with dark texts – seen at a glance in sunlight, and never mistaken for the selected one.

/** Texts and symbols on the white face of a focused button. */
val FocusInk = Color(0xFF06222C)

@Composable
fun Modifier.buttonFace(shape: Shape, fill: Color, focused: Boolean, selected: Boolean = false, line: Color? = NorthstarColors.Line): Modifier = when {
    focused -> background(Color.White, shape)
    selected -> depth(shape, accentColors.selected, null, pressed = true).border(2.dp, accentColors.accent, shape)
    else -> depth(shape, fill, line)
}

/** A short bar in the accent color at the bottom edge: the page or view that is shown. */
@Composable
fun Modifier.shownMark(shown: Boolean): Modifier {
    if (!shown) return this
    val color = accentColors.accent
    return drawWithContent {
        drawContent()
        val w = size.width * 0.42f; val h = 3.dp.toPx()
        drawRoundRect(color, Offset((size.width - w) / 2, size.height - h - 4.dp.toPx()), Size(w, h), CornerRadius(h / 2))
    }
}

/** The symbol of a button on its small field: in the accent color, filled with it on the [selected] button; [signal]: a color of its own instead (SOS). */
@Composable
fun ButtonSymbol(icon: ImageVector, description: String?, focused: Boolean, selected: Boolean, size: Dp = 34.dp, signal: Color? = null) {
    val c = accentColors
    Box(
        Modifier.size(size).background(if (focused) FocusInk else signal ?: if (selected) c.accent else c.chip, RoundedCornerShape(size * 0.28f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (signal != null) Color.White else if (selected && !focused) c.onAccent else c.ink, modifier = Modifier.size(size * 0.68f)) }
}
