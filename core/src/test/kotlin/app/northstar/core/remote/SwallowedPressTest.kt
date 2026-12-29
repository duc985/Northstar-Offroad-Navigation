package app.northstar.core.remote

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SwallowedPressTest {
    private val keys = SwallowedPress().apply { inFront(1_000) }

    @Test
    fun `up without down is a whole press, once`() {
        assertTrue(keys.onUp(20, 2_000))
        keys.onDown(20)
        assertFalse(keys.onUp(20, 2_500))
        assertTrue(keys.onUp(20, 3_000)) // touched again in between
    }

    @Test
    fun `pressed in another app - released in Northstar`() {
        assertFalse(keys.onUp(22, 900))
    }

    @Test
    fun `Escape never leaves touch mode, so a lone release means nothing`() {
        assertFalse(keys.onUp(111, 2_000))
    }
}
