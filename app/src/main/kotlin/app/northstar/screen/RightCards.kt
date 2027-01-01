package app.northstar.screen

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The cards at the right edge of the whole map: [top] from the top and in the corner below it [card] (elevation or overview).
 * It has to fit in whole, or at least [lowest] high. [tiles] (cameras) are always there, also in the corner. What finds no
 * room below the top cards (phone on its side) goes beside them, but never over the cards on the left ([leftWidth]).
 * The map's scale keeps its corner, [scale] high, unless the tiles have no other room.
 */
@Composable
internal fun RightCards(
    modifier: Modifier, leftWidth: Dp, scale: Dp, tiles: (@Composable () -> Unit)?, card: (@Composable () -> Unit)?, lowest: Dp?, top: @Composable ColumnScope.() -> Unit,
) {
    // Groups for the remote's frame: from card to card, not to the crosshair in the middle of the map
    val cards = @Composable { Column(Modifier.focusGroup(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp), content = top) }
    Layout(listOf(cards, { Box(Modifier.focusGroup()) { tiles?.invoke() } }, { Box { card?.invoke() } }), modifier) { (topSlot, tileSlot, cardSlot), size ->
        val gap = 8.dp.roundToPx()
        val width = size.maxWidth; val height = size.maxHeight
        val upper = topSlot.first().measure(Constraints(maxWidth = width, maxHeight = height))
        val used = if (upper.height > 0) upper.height + gap else 0
        val beside = if (upper.width > 0) upper.width + gap else 0
        val widthBeside = (width - leftWidth.roundToPx() - beside).coerceAtLeast(0)
        val tile = tileSlot.first().measure(Constraints(maxWidth = widthBeside, maxHeight = height))
        val floor = height - scale.roundToPx()
        val tileUnder = used + tile.height <= height
        val tileBottom = if (tileUnder && used + tile.height > floor) height else floor
        val below = floor - used - if (tile.height > 0) tile.height + gap else 0
        val limit = when { lowest == null -> Constraints.Infinity; below >= lowest.roundToPx() -> below; else -> floor }
        val low = cardSlot.first().measure(Constraints(maxHeight = limit))
        layout(width, height) {
            upper.place(width - upper.width, 0)
            if (tile.height > 0) tile.place(width - tile.width - if (tileUnder) 0 else beside, tileBottom - tile.height)
            if (low.height in 1..below) low.place(width - low.width, used + below - low.height)
            else if (low.height in 1..floor && tile.height == 0 && low.width <= widthBeside) low.place(width - beside - low.width, floor - low.height)
        }
    }
}
