package app.northstar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FirstFitTest {
    private val sizes = listOf(150, 125)

    @Test
    fun `the fullest version that fits`() {
        assertEquals(0, firstFit(sizes, 400, 0, 0, 8))
        assertEquals(0, firstFit(sizes, 298, 0, 140, 8))
        assertEquals(1, firstFit(sizes, 297, 0, 140, 8))
        assertEquals(1, firstFit(sizes, 290, 0, 140, 8))
        assertEquals(0, firstFit(sizes, 150, 0, 0, 8), "no gap where there is no card")
    }

    @Test
    fun `none when the other cards need the room`() {
        assertNull(firstFit(sizes, 420, 170, 140, 8))
        assertNull(firstFit(sizes, 100, 200, 0, 8))
        assertNull(firstFit(emptyList(), 400, 0, 0, 8))
    }
}
