package app.northstar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * How surfaces look: [FLAT] (plain fill and a thin line), [RAISED] (drop shadow, light-to-dark gradient and a
 * bright top edge, like a pressed-out button) or [GLASS] (see-through over the map with a bright rim and shadow).
 * Chosen in the settings; every panel, card, tile and button draws itself with [depth].
 */
enum class UiStyle(val label: String) { FLAT("Flat"), RAISED("Raised"), GLASS("Glass") }

val LocalUiStyle = staticCompositionLocalOf { UiStyle.RAISED }

/**
 * Fill and edge of a surface in the current [UiStyle]. [color] is its flat color, [line] its flat outline
 * (null: none). [pressed] (a selected button) shows it pressed in: no shadow, darker at the top.
 */
fun Modifier.depth(shape: Shape, color: Color, line: Color? = NorthstarColors.Line, pressed: Boolean = false): Modifier = composed {
    when (LocalUiStyle.current) {
        UiStyle.FLAT -> background(color, shape).then(if (line != null) Modifier.border(1.dp, line, shape) else Modifier)
        UiStyle.RAISED -> {
            // Solid (a see-through fill would let the shadow show through it, e.g. the tinted switched-on tiles)
            val base = if (color.alpha < 1f) color.compositeOver(NorthstarColors.Night) else color
            // Dark petrol gets its light in petrol: white would turn it gray
            val top = if (!pressed && base.luminance() < 0.1f) PETROL_LIGHT.copy(alpha = 0.12f).compositeOver(base) else lighten(base, if (pressed) -0.06f else 0.07f)
            val bottom = lighten(base, if (pressed) 0.08f else -0.06f)
            (if (pressed) Modifier else Modifier.shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black))
                .background(Brush.verticalGradient(listOf(top, bottom)), shape)
                // Light from above: bright top edge fading out, a dark line at the bottom
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        if (pressed) listOf(Color.Black.copy(alpha = 0.45f), Color.White.copy(alpha = 0.10f))
                        else listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.55f)),
                    ),
                    shape,
                )
        }
        UiStyle.GLASS -> {
            // See-through (no real blur behind – Android draws the map in its own view), bright rim, soft shadow
            // A selected button stays solid (it must stand out in sunlight)
            val alpha = if (pressed) 1f else if (color.alpha < 1f) 0.74f else 0.78f
            Modifier.shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .background(
                    Brush.verticalGradient(listOf(lighten(color, 0.12f).copy(alpha = alpha), color.copy(alpha = alpha * 0.85f))),
                    shape,
                )
                .border(
                    1.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.12f))),
                    shape,
                )
        }
    }
}

/** The light on top of a dark raised surface. */
internal val PETROL_LIGHT = Color(0xFF35B5DC)

/** True while the surfaces draw their own shadow and edges (not flat). */
@Composable
fun isRaisedStyle(): Boolean = LocalUiStyle.current != UiStyle.FLAT

/** [c] mixed with white ([amount] > 0) or black (< 0), alpha kept. */
private fun lighten(c: Color, amount: Float): Color {
    val over = if (amount >= 0) Color.White else Color.Black
    val mixed = over.copy(alpha = kotlin.math.abs(amount)).compositeOver(c.copy(alpha = 1f))
    return mixed.copy(alpha = c.alpha)
}
