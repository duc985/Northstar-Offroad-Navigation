package app.northstar.core

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ButtonRowsTest {
    @Test
    fun `all in one row while the longest label fits`() {
        assertEquals(5, ButtonRows.columns(5, widest = 60, gap = 8, width = 332))
        assertEquals(3, ButtonRows.columns(3, widest = 100, gap = 8, width = 316))
    }

    @Test
    fun `one pixel too little makes even rows`() {
        assertEquals(3, ButtonRows.columns(5, widest = 60, gap = 8, width = 331))
        assertEquals(2, ButtonRows.columns(4, widest = 100, gap = 8, width = 420))
        assertEquals(3, ButtonRows.columns(6, widest = 60, gap = 8, width = 331))
    }

    @Test
    fun `at most as many as wanted, at least one`() {
        assertEquals(3, ButtonRows.columns(5, widest = 10, gap = 8, width = 1000, max = 3))
        assertEquals(1, ButtonRows.columns(3, widest = 500, gap = 8, width = 300))
        assertEquals(1, ButtonRows.columns(0, widest = 0, gap = 0, width = 0))
    }
}
