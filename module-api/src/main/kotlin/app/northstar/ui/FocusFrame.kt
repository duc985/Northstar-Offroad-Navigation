package app.northstar.ui

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Click indication for all of Northstar: the usual ripple on touch, plus a thick frame in [color] around the element
 * that has the keyboard focus – visible at a glance when a handlebar remote moves through the buttons.
 */
class FocusFrameIndication(internal val color: Color, private val shape: Shape = RoundedCornerShape(12.dp)) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusFrameNode(interactionSource, color, shape)
    override fun equals(other: Any?) = other is FocusFrameIndication && other.color == color && other.shape == shape
    override fun hashCode() = 31 * color.hashCode() + shape.hashCode()

    /** The same frame around a button of another [shape] (with the usual corners the button would cut it off). */
    fun around(shape: Shape) = FocusFrameIndication(color, shape)
}

/** The indication of the theme with its frame in the [shape] the button is clipped to. */
@Composable
fun frameAround(shape: Shape): Indication {
    val theme = LocalIndication.current
    return remember(theme, shape) { (theme as? FocusFrameIndication)?.around(shape) ?: theme }
}

/**
 * The same frame for what Material draws itself (Surface with a click, icon buttons, menu entries): those bring their
 * own ripple and never ask the theme's indication.
 */
@Composable
fun Modifier.framedOnFocus(shape: Shape): Modifier {
    val color = (LocalIndication.current as? FocusFrameIndication)?.color ?: return this
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }.drawWithContent {
        drawContent()
        if (focused) drawFrame(color, shape)
    }
}

private fun DrawScope.drawFrame(color: Color, shape: Shape) {
    val w = 4.dp.toPx()
    val outline = shape.createOutline(Size(size.width - w, size.height - w), layoutDirection, this)
    translate(w / 2, w / 2) { drawOutline(outline, color, style = Stroke(w)) }
}

private class FocusFrameNode(private val source: InteractionSource, private val color: Color, private val shape: Shape) : DelegatingNode(), DrawModifierNode {
    private var focused = false

    init { delegate(ripple().create(source)) }

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect {
                when (it) {
                    is FocusInteraction.Focus -> { focused = true; invalidateDraw() }
                    is FocusInteraction.Unfocus -> { focused = false; invalidateDraw() }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused) drawFrame(color, shape)
    }
}
