package app.northstar.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccentTest {
    @Test
    fun `every accent reads on the dark cards and text reads on it`() {
        for (a in NorthstarAccent.entries) {
            val c = a.colors
            assertTrue(contrast(c.accent, NorthstarColors.Night) >= 5.0, "${a.label} on night ${contrast(c.accent, NorthstarColors.Night)}")
            assertTrue(contrast(c.onAccent, c.accent) >= 5.0, "text on ${a.label} ${contrast(c.onAccent, c.accent)}")
            assertTrue(contrast(Color.White, c.heroTop) >= 7.0, "white on the card of ${a.label}")
        }
    }

    @Test
    fun `buttons read in every accent, on every face`() {
        val c = NorthstarColors
        // The raised look is lighter at the top of a tile
        val lit = PETROL_LIGHT.copy(alpha = 0.12f).compositeOver(c.Tile)
        assertTrue(contrast(c.Muted, c.Tile) >= 9.0 && contrast(c.Muted, lit) >= 9.0, "secondary text ${contrast(c.Muted, lit)}")
        for (signal in listOf(c.Trail, c.Warn, c.Danger)) {
            assertTrue(contrast(signal, c.Tile) >= 4.5, "$signal on a tile ${contrast(signal, c.Tile)}")
            assertTrue(contrast(c.OnSignal, signal) >= 6.0, "text on $signal ${contrast(c.OnSignal, signal)}")
        }
        assertTrue(contrast(FocusInk, Color.White) >= 15.0)
        for (a in NorthstarAccent.entries) {
            val x = a.colors
            assertTrue(contrast(x.ink, c.Tile) >= 4.5, "${a.label} text on a button ${contrast(x.ink, c.Tile)}")
            assertTrue(contrast(x.ink, x.chip) >= 3.0, "${a.label} symbol ${contrast(x.ink, x.chip)}")
            assertTrue(contrast(x.ink, FocusInk) >= 3.0, "${a.label} symbol, focused ${contrast(x.ink, FocusInk)}")
            assertTrue(contrast(Color.White, x.selected) >= 6.0, "${a.label} selected ${contrast(Color.White, x.selected)}")
            assertTrue(contrast(x.accent, c.Tile) >= 3.0, "${a.label} edge ${contrast(x.accent, c.Tile)}")
        }
    }

    @Test
    fun `accents saved before 0 5 4 as a number`() {
        assertEquals(NorthstarAccent.ICE, NorthstarAccent.saved(null, 0))
        assertEquals(NorthstarAccent.GREEN, NorthstarAccent.saved(null, 1)) // was trail lime
        assertEquals(NorthstarAccent.ICE, NorthstarAccent.saved(null, 2)) // was the wallpaper color
        assertEquals(NorthstarAccent.RED, NorthstarAccent.saved("RED", 1))
        assertEquals(NorthstarAccent.ICE, NorthstarAccent.saved("PURPLE", 1))
    }

    @Test
    fun `contrast is symmetric and spans 1 to 21`() {
        assertEquals(21.0, contrast(Color.White, Color.Black), 0.01)
        assertEquals(1.0, contrast(NorthstarColors.Night, NorthstarColors.Night), 0.001)
        assertEquals(contrast(Color.Red, Color.Blue), contrast(Color.Blue, Color.Red))
    }
}
