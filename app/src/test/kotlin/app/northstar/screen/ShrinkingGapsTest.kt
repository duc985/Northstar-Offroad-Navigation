package app.northstar.screen

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class ShrinkingGapsTest {
    private fun place(total: Int, vararg sizes: Int): List<Int> {
        val out = IntArray(sizes.size)
        with(ShrinkingGaps(8.dp)) { Density(1f).arrange(total, sizes, out) }
        return out.toList()
    }

    @Test
    fun `full gaps with room, smaller ones without, never an overlap`() {
        assertEquals(listOf(0, 18, 36), place(100, 10, 10, 10))
        assertEquals(listOf(0, 13, 26), place(36, 10, 10, 10))
        assertEquals(listOf(0, 10, 20), place(30, 10, 10, 10))
        assertEquals(listOf(0, 10, 20), place(20, 10, 10, 10), "too much for the height")
        assertEquals(listOf(0), place(5, 10))
        assertEquals(emptyList(), place(5))
    }
}
