package app.northstar.core.remote

import app.northstar.core.remote.RemoteAction.Focus
import app.northstar.core.remote.RemoteAction.MenuMode
import app.northstar.core.remote.RemoteAction.Pan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemoteInputTest {

    private fun RemoteInput.run(from: Long, to: Long): List<RemoteAction> {
        val out = mutableListOf<RemoteAction>()
        var t = from
        while (t <= to) { out += tick(t); t += RemoteInput.TICK_MS }
        return out
    }

    @Test
    fun `dmd remote 2 key codes`() {
        assertEquals(RemoteButton.UP, RemoteKeys.button(19))
        assertEquals(RemoteButton.RIGHT, RemoteKeys.button(22))
        assertEquals(RemoteButton.A, RemoteKeys.button(66))
        assertEquals(RemoteButton.B, RemoteKeys.button(111))
        assertEquals(RemoteButton.ZOOM_IN, RemoteKeys.button(136))
        assertEquals(RemoteButton.ZOOM_OUT, RemoteKeys.button(137))
        assertEquals(null, RemoteKeys.button(24)) // volume keys stay Northstar's own
    }

    @Test
    fun `gamepad hat turns into arrow keys`() {
        val s = StickKeys()
        assertEquals(listOf(22 to true), s.update(1f, 0f))
        assertTrue(s.update(0.9f, 0.1f).isEmpty())
        assertEquals(listOf(22 to false, 21 to true), s.update(-1f, 0f))
        assertEquals(listOf(21 to false, 19 to true), s.update(0f, -1f))
        assertEquals(listOf(19 to false), s.update(0f, 0f))
    }

    @Test
    fun `a stick trembling half way is one push`() {
        val s = StickKeys()
        assertEquals(listOf(22 to true), s.update(0.52f, 0f))
        assertTrue(s.update(0.45f, 0f).isEmpty())
        assertTrue(s.update(0.55f, 0f).isEmpty())
        assertEquals(listOf(22 to false), s.update(0.1f, 0f))
    }

    @Test
    fun `other zoom codes`() {
        assertEquals(RemoteButton.ZOOM_IN, RemoteKeys.button(168))
        assertEquals(RemoteButton.ZOOM_OUT, RemoteKeys.button(93))
        assertEquals(null, RemoteKeys.button(4)) // Android back stays the system's
    }

    @Test
    fun `short press of A recenters, B toggles north up`() {
        val r = RemoteInput()
        assertTrue(r.press(RemoteButton.A, 0).isEmpty())
        assertEquals(listOf(RemoteAction.Recenter), r.release(RemoteButton.A, 200))
        r.press(RemoteButton.B, 300)
        assertEquals(listOf(RemoteAction.ToggleNorthUp), r.release(RemoteButton.B, 400))
    }

    @Test
    fun `holding B marks a waypoint once, without toggling north up`() {
        val r = RemoteInput()
        r.press(RemoteButton.B, 0)
        assertEquals(listOf(RemoteAction.MarkWaypoint), r.run(0, 2000))
        assertTrue(r.release(RemoteButton.B, 2100).isEmpty())
        // In menu mode B held stays "back"
        r.press(RemoteButton.A, 3000); r.run(3000, 4000); r.release(RemoteButton.A, 4000)
        r.press(RemoteButton.B, 5000)
        assertTrue(r.run(5000, 7000).isEmpty())
        assertEquals(listOf(RemoteAction.Back), r.release(RemoteButton.B, 7000))
    }

    @Test
    fun `rocker zooms once per press and repeats while held`() {
        val r = RemoteInput()
        assertEquals(listOf(RemoteAction.ZoomIn), r.press(RemoteButton.ZOOM_IN, 0))
        assertTrue(r.run(0, 550).isEmpty())
        val held = r.run(600, 1450) // repeats at 600, 1000, 1400
        assertEquals(3, held.size)
        r.release(RemoteButton.ZOOM_IN, 1460)
        assertTrue(r.run(1500, 3000).isEmpty())
    }

    @Test
    fun `keyboard auto repeat of down events is ignored`() {
        val r = RemoteInput()
        assertEquals(1, r.press(RemoteButton.ZOOM_OUT, 0).size)
        assertTrue(r.press(RemoteButton.ZOOM_OUT, 30).isEmpty())
    }

    @Test
    fun `a lost release doesn't block the button`() {
        val r = RemoteInput()
        assertEquals(listOf(RemoteAction.CenterKey), r.press(RemoteButton.CENTER, 0))
        // its release went elsewhere (a popup opened) – the next press still works
        assertEquals(listOf(RemoteAction.CenterKey), r.press(RemoteButton.CENTER, 5_000))
        // keyboard auto repeat keeps a held button held, also past the gap
        r.press(RemoteButton.ZOOM_IN, 10_000)
        var t = 10_500L
        while (t < 13_000) { assertTrue(r.press(RemoteButton.ZOOM_IN, t).isEmpty()); t += 50 }
    }

    @Test
    fun `a button held without end stops repeating`() {
        val r = RemoteInput()
        r.press(RemoteButton.UP, 0)
        assertTrue(r.run(0, 5_000).isNotEmpty())
        r.run(5_050, RemoteInput.MAX_HOLD_MS)
        assertTrue(!r.anyHeld)
        assertTrue(r.run(RemoteInput.MAX_HOLD_MS, RemoteInput.MAX_HOLD_MS + 2_000).isEmpty())
    }

    @Test
    fun `a button a keyboard keeps repeating stays held past the limit`() {
        val r = RemoteInput()
        r.press(RemoteButton.A, 0)
        var t = 500L
        val out = mutableListOf<RemoteAction>()
        while (t < RemoteInput.MAX_HOLD_MS + 3_000) { out += r.press(RemoteButton.A, t); out += r.tick(t); t += 50 }
        // one long press = menu mode on, and nothing more while it is held
        assertEquals(listOf<RemoteAction>(RemoteAction.MenuMode(true)), out)
        assertTrue(r.anyHeld)
    }

    @Test
    fun `joystick pans in screen directions`() {
        val r = RemoteInput()
        assertEquals(listOf(Pan(0, -1, step = true)), r.press(RemoteButton.UP, 0))
        r.release(RemoteButton.UP, 10)
        assertEquals(listOf(Pan(-1, 0, step = true)), r.press(RemoteButton.LEFT, 120))
        // Held: the map keeps moving, a frame doesn't
        val held = r.run(220, 620)
        assertTrue(held.size >= 4)
        assertTrue(held.none { (it as Pan).step })
    }

    @Test
    fun `holding A switches menu mode, joystick then moves focus`() {
        val r = RemoteInput()
        r.press(RemoteButton.A, 0)
        assertEquals(listOf(MenuMode(true)), r.run(0, 1000))
        assertTrue(r.release(RemoteButton.A, 1100).isEmpty()) // long press: no select/recenter afterwards
        assertEquals(listOf(Focus(RemoteButton.RIGHT)), r.press(RemoteButton.RIGHT, 1200))
        r.release(RemoteButton.RIGHT, 1250)
        r.press(RemoteButton.A, 1300)
        assertEquals(listOf(RemoteAction.Select), r.release(RemoteButton.A, 1400))
        r.press(RemoteButton.B, 1500)
        assertEquals(listOf(RemoteAction.Back), r.release(RemoteButton.B, 1600))
        r.press(RemoteButton.A, 2000)
        assertEquals(listOf(MenuMode(false)), r.run(2000, 3000))
        r.release(RemoteButton.A, 3000)
        assertEquals(listOf(Pan(0, 1, step = true)), r.press(RemoteButton.DOWN, 3100))
    }

    private fun inMenuMode() = RemoteInput().apply { press(RemoteButton.A, 0); run(0, 1000); release(RemoteButton.A, 1000) }

    @Test
    fun `menu mode - a held joystick is one step`() {
        val r = inMenuMode()
        assertEquals(listOf<RemoteAction>(Focus(RemoteButton.RIGHT)), r.press(RemoteButton.RIGHT, 2000))
        assertTrue(r.run(2000, 9000).isEmpty())
        // Let go and pushed again: the next step
        r.release(RemoteButton.RIGHT, 9000)
        assertEquals(listOf<RemoteAction>(Focus(RemoteButton.RIGHT)), r.press(RemoteButton.RIGHT, 9200))
    }

    @Test
    fun `menu mode - rolling to another direction needs the middle first`() {
        val r = inMenuMode()
        r.press(RemoteButton.RIGHT, 2000)
        assertTrue(r.press(RemoteButton.DOWN, 2100).isEmpty())
        r.release(RemoteButton.RIGHT, 2120)
        assertTrue(r.run(2120, 4000).isEmpty())
        r.release(RemoteButton.DOWN, 4000)
        assertEquals(listOf<RemoteAction>(Focus(RemoteButton.DOWN)), r.press(RemoteButton.DOWN, 4200))
    }

    @Test
    fun `next button starts menu mode, then steps`() {
        val r = RemoteInput()
        assertEquals(listOf<RemoteAction>(MenuMode(true)), r.press(RemoteButton.NEXT, 0))
        assertTrue(r.run(0, RemoteInput.FOCUS_FIRST_REPEAT_MS - RemoteInput.TICK_MS).isEmpty())
        r.release(RemoteButton.NEXT, 460)
        assertEquals(listOf<RemoteAction>(Focus(RemoteButton.NEXT)), r.press(RemoteButton.NEXT, 1000))
        r.release(RemoteButton.NEXT, 1100)
        assertEquals(listOf<RemoteAction>(Focus(RemoteButton.PREVIOUS)), r.press(RemoteButton.PREVIOUS, 1200))
        r.release(RemoteButton.PREVIOUS, 1300)
        r.press(RemoteButton.A, 1400)
        assertEquals(listOf<RemoteAction>(RemoteAction.Select), r.release(RemoteButton.A, 1500))
    }

    @Test
    fun `single functions act once per press`() {
        val r = RemoteInput()
        for ((b, a) in listOf(RemoteButton.CENTER to RemoteAction.CenterKey, RemoteButton.TRACK_UP to RemoteAction.TrackUpKey, RemoteButton.WAYPOINT to RemoteAction.MarkWaypoint)) {
            assertEquals(listOf<RemoteAction>(a), r.press(b, 0))
            assertTrue(r.run(0, 3000).isEmpty())
            assertTrue(r.release(b, 3000).isEmpty())
        }
    }
}