package app.northstar.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/**
 * Rows from the top with [gap] between them – less where the height doesn't allow it (status line on, small tablet), so
 * the rows move together before the last one is cut off.
 */
internal class ShrinkingGaps(private val gap: Dp) : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val free = (totalSize - sizes.sum()).coerceAtLeast(0)
        val each = if (sizes.size > 1) minOf(gap.roundToPx(), free / (sizes.size - 1)) else 0
        var y = 0
        for (i in sizes.indices) { outPositions[i] = y; y += sizes[i] + each }
    }
}
