package app.northstar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.northstar.core.ButtonRows

private val GAP = 8.dp
private val SIDE = 16.dp
private val SIDE_TIGHT = 8.dp

/**
 * A choice as large buttons of equal width over the full width, the [selected] one pressed in. Side by side where every label
 * fits (at most [perRow]), else in even rows: on a phone or with a large system font no label is cut.
 */
@Composable
fun ChoiceChips(labels: List<String>, selected: (Int) -> Boolean, height: Dp = 44.dp, perRow: Int = labels.size, onSelect: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widest = labels.maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width + 1 } ?: return@BoxWithConstraints
        val columns: Int
        val side: Dp
        with(LocalDensity.current) {
            val gap = GAP.roundToPx()
            columns = ButtonRows.columns(labels.size, widest + 2 * SIDE_TIGHT.roundToPx(), gap, constraints.maxWidth, perRow)
            side = if (widest + 2 * SIDE.roundToPx() <= (constraints.maxWidth - gap * (columns - 1)) / columns) SIDE else SIDE_TIGHT
        }
        Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
            for (row in labels.indices.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    for (i in row) RaisedChip(labels[i], selected(i), Modifier.weight(1f), height, side) { onSelect(i) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
