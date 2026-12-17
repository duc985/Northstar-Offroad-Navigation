package app.northstar.ui

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.ripple
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
class FocusFrameIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusFrameNode(interactionSource, color)
    override fun equals(other: Any?) = other is FocusFrameIndication && other.color == color
    override fun hashCode() = color.hashCode()
}

private class FocusFrameNode(private val source: InteractionSource, private val color: Color) : DelegatingNode(), DrawModifierNode {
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
        if (!focused) return
        val w = 4.dp.toPx()
        drawRoundRect(
            color, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(w),
        )
    }
}
