package app.northstar.core.remote

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DoublePressTest {
    @Test
    fun `twice in a row counts once`() {
        val d = DoublePress()
        assertFalse(d.press(1_000)); assertTrue(d.press(1_500))
        assertFalse(d.press(1_900), "the third starts anew"); assertTrue(d.press(2_300))
    }

    @Test
    fun `too slow or something in between`() {
        val d = DoublePress()
        assertFalse(d.press(1_000)); assertFalse(d.press(1_700)); assertTrue(d.press(2_000))
        assertFalse(d.press(5_000)); d.forget(); assertFalse(d.press(5_200))
    }
}
