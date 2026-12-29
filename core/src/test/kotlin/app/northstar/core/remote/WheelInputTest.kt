package app.northstar.core.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WheelInputTest {
    /** Android key code → what it does. */
    private fun action(code: Int, onButtons: Boolean, map: RemoteKeyMap = RemoteKeyMap()): WheelAction? =
        map.button(code)?.let(WheelInput::keyOf)?.let { WheelInput.action(it, onButtons) }

    @Test
    fun `default keys of the WunderLINQ on the map`() {
        assertEquals(WheelAction.ZOOM_IN, action(19, false))
        assertEquals(WheelAction.ZOOM_OUT, action(20, false))
        assertEquals(WheelAction.SHOW_FRAME, action(21, false))
        assertEquals(WheelAction.COMPASS, action(22, false))
        assertEquals(WheelAction.LEAVE_APP, action(111, false))
        assertEquals(WheelAction.MY_POSITION, action(66, false))
    }

    @Test
    fun `with a frame, menu or dialog`() {
        assertEquals(WheelAction.PREVIOUS, action(19, true))
        assertEquals(WheelAction.NEXT, action(20, true))
        for (back in listOf(21, 111)) assertEquals(WheelAction.BACK, action(back, true))
        for (press in listOf(22, 66)) assertEquals(WheelAction.PRESS, action(press, true))
    }

    @Test
    fun `a taught key replaces a movement, zoom keys stay zoom keys`() {
        val map = RemoteKeyMap().teach(24, RemoteButton.UP).map // volume up
        assertEquals(WheelAction.ZOOM_IN, action(24, false, map))
        assertNull(action(81, false)) // "+" is the rocker's zoom, no movement of the wheel
        assertEquals(RemoteButton.ZOOM_IN, RemoteKeyMap().button(81))
    }

    @Test
    fun `every click of a quick turn counts`() {
        val p = KeyPresses()
        var t = 1_000L
        repeat(20) { assertTrue(p.down(20, t)); t += 8; assertEquals(8, p.up(20, t)); t += 12 }
    }

    @Test
    fun `a held key counts once`() {
        val p = KeyPresses()
        assertTrue(p.down(66, 0))
        var t = 400L
        while (t < 3_000) { assertFalse(p.down(66, t)); t += 50 }
        assertEquals(3_000, p.up(66, 3_000))
        assertTrue(p.down(66, 3_020))
    }

    @Test
    fun `a lost release doesn't swallow the next press`() {
        val p = KeyPresses()
        assertTrue(p.down(111, 0)) // closed the dialog, the release went with it
        assertTrue(p.down(111, 200))
        assertTrue(p.down(111, 5_000))
        assertNull(p.up(20, 5_100))
    }

    @Test
    fun `other remotes are off with the wheel - its own movements and taught functions stay`() {
        assertEquals(setOf(RemoteButton.ZOOM_IN, RemoteButton.ZOOM_OUT), RemoteButton.entries.filterNot(WheelInput::uses).toSet())
    }

    @Test
    fun `switched to the wheel while the remote holds a button - nothing goes on repeating`() {
        val remote = RemoteInput()
        remote.press(RemoteButton.ZOOM_IN, 0)
        remote.press(RemoteButton.UP, 0)
        assertEquals(emptyList<RemoteAction>(), remote.letGo())
        assertEquals(false, remote.anyHeld)
        assertEquals(emptyList<RemoteAction>(), remote.tick(5_000))
    }
}
