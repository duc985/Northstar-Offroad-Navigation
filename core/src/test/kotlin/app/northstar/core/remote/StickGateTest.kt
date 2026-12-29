package app.northstar.core.remote

import app.northstar.core.remote.RemoteButton.DOWN
import app.northstar.core.remote.RemoteButton.LEFT
import app.northstar.core.remote.RemoteButton.RIGHT
import app.northstar.core.remote.RemoteButton.UP
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StickGateTest {

    @Test
    fun `held is one step, keyboard auto repeat included`() {
        val g = StickGate()
        assertTrue(g.press(RIGHT, 0))
        for (t in 500L..12_000L step 50) assertFalse(g.press(RIGHT, t))
    }

    @Test
    fun `a slanted push is one step`() {
        val g = StickGate()
        assertTrue(g.press(RIGHT, 0))
        assertFalse(g.press(DOWN, 0))
        g.release(RIGHT, 300)
        assertFalse(g.press(RIGHT, 500)) // DOWN is still held
        g.release(RIGHT, 600); g.release(DOWN, 610)
        assertTrue(g.press(DOWN, 800))
    }

    @Test
    fun `swinging past the middle is ignored`() {
        val g = StickGate()
        g.press(RIGHT, 0); g.release(RIGHT, 100)
        assertFalse(g.press(LEFT, 130))
        g.release(LEFT, 160)
        assertTrue(g.press(LEFT, 300))
    }

    @Test
    fun `quick pushes all count`() {
        val g = StickGate()
        for (i in 0L..9L) { assertTrue(g.press(RIGHT, i * 200)); g.release(RIGHT, i * 200 + 100) }
    }

    @Test
    fun `a lost release doesn't block the joystick`() {
        val g = StickGate()
        assertTrue(g.press(RIGHT, 0))
        assertTrue(g.press(RIGHT, 1_500)) // the same direction: a second later
        assertTrue(g.press(UP, 1_500 + RemoteInput.MAX_HOLD_MS)) // another one: after the longest hold
    }
}
