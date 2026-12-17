package app.northstar.ui

import androidx.compose.ui.graphics.Color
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
