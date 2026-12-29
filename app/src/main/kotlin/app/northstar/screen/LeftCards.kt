package app.northstar.screen

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import app.northstar.core.firstFit

/**
 * The cards at the left edge of the map: [top] from the top, [bottom] at the bottom (they come first, as in one column),
 * and below the top ones the first version of [optional] – the fullest first – that fits into the rest, or none. So it
 * never covers or squeezes a turn, the elevation or the overview map.
 */
@Composable
internal fun LeftCards(
    modifier: Modifier, top: @Composable ColumnScope.() -> Unit, optional: List<@Composable () -> Unit>, bottom: @Composable ColumnScope.() -> Unit,
) {
    // Groups for the remote's frame: from card to card, not to the crosshair in the middle of the map
    val group: (@Composable ColumnScope.() -> Unit) -> (@Composable () -> Unit) =
        { cards -> { Column(Modifier.fillMaxWidth().focusGroup(), verticalArrangement = Arrangement.spacedBy(8.dp), content = cards) } }
    Layout(listOf(group(top), group(bottom)) + optional, modifier) { slots, size ->
        val gap = 8.dp.roundToPx()
        val loose = size.copy(minWidth = 0, minHeight = 0)
        val upper = slots[0].first().measure(loose)
        val used = if (upper.height > 0) upper.height + gap else 0
        val lower = slots[1].first().measure(loose.copy(maxHeight = (size.maxHeight - used).coerceAtLeast(0)))
        val versions = slots.drop(2).mapNotNull { it.firstOrNull()?.measure(loose) }
        val fit = firstFit(versions.map { it.height }, size.maxHeight, upper.height, lower.height, gap)
        layout(size.maxWidth, size.maxHeight) {
            upper.place(0, 0)
            fit?.let { versions[it].place(0, used) }
            lower.place(0, size.maxHeight - lower.height)
        }
    }
}
