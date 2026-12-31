package app.northstar.core.overlay

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PinTapTest {
    @Test
    fun `the head, with room for gloves`() {
        assertTrue(PinTap.isOnHead(0f, -36f, 0f))
        assertTrue(PinTap.isOnHead(20f, -50f, 0f))
        assertFalse(PinTap.isOnHead(40f, -36f, 0f))
    }

    @Test
    fun `what the tip stands on is not the pin`() {
        assertFalse(PinTap.isOnHead(0f, 0f, 0f))
        assertFalse(PinTap.isOnHead(0f, 20f, 0f))
    }

    @Test
    fun `upright on a turned map`() {
        // Turned by 90 degrees to the right, what is left of the tip on the map is above it on the screen
        assertTrue(PinTap.isOnHead(-36f, 0f, 90f))
        assertFalse(PinTap.isOnHead(0f, -36f, 90f))
        assertTrue(PinTap.isOnHead(0f, 36f, 180f))
    }
}
