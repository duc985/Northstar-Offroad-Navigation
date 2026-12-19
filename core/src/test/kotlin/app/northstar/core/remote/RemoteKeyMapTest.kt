package app.northstar.core.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteKeyMapTest {
    private val volumeUp = 24

    @Test
    fun `without learned keys it is the DMD Remote 2`() {
        val m = RemoteKeyMap()
        for (code in 0..300) assertEquals(RemoteKeys.button(code), m.button(code))
        assertEquals(136, m.defaultKeys(RemoteButton.ZOOM_IN).first())
        assertTrue(m.defaultKeys(RemoteButton.NEXT).isEmpty())
    }

    @Test
    fun `every default key is in the list`() {
        assertEquals((0..1000).filter { RemoteKeys.button(it) != null }, RemoteKeys.ALL.sorted())
    }

    @Test
    fun `a learned key takes its new function, the others stay`() {
        val m = RemoteKeyMap().learn(volumeUp, RemoteButton.NEXT).learn(RemoteKeys.ENTER, RemoteButton.ZOOM_IN)
        assertEquals(RemoteButton.NEXT, m.button(volumeUp))
        assertEquals(RemoteButton.ZOOM_IN, m.button(RemoteKeys.ENTER))
        assertEquals(RemoteButton.ZOOM_IN, m.button(RemoteKeys.F6)) // the DMD key keeps working
        assertFalse(RemoteKeys.ENTER in m.defaultKeys(RemoteButton.A))
    }

    @Test
    fun `one learned key per function, the last one counts`() {
        val m = RemoteKeyMap().learn(100, RemoteButton.B).learn(101, RemoteButton.B).learn(101, RemoteButton.A)
        assertNull(m.button(100)); assertEquals(RemoteButton.A, m.button(101))
        assertNull(m.learnedKey(RemoteButton.B)); assertEquals(101, m.learnedKey(RemoteButton.A))
        assertTrue(m.forget(RemoteButton.A).learned.isEmpty())
    }

    @Test
    fun `saved and read again, nonsense skipped`() {
        val m = RemoteKeyMap().learn(volumeUp, RemoteButton.NEXT).learn(99, RemoteButton.WAYPOINT)
        assertEquals(m.learned, RemoteKeyMap.parse(m.store()).learned)
        assertEquals(mapOf(99 to RemoteButton.B), RemoteKeyMap.parse("x;=;12;4=A;-5=A;7=NOPE;99=B;;").learned)
        assertTrue(RemoteKeyMap.parse(null).learned.isEmpty())
    }

    @Test
    fun `teaching a key another function had swaps the two`() {
        // Rocker the other way round: zoom in = the DMD zoom-out key → zoom out gets the DMD zoom-in key
        val t = RemoteKeyMap().teach(RemoteKeys.F7, RemoteButton.ZOOM_IN)
        assertEquals(RemoteButton.ZOOM_OUT, t.takenFrom); assertEquals(RemoteKeys.F6, t.given)
        assertEquals(RemoteButton.ZOOM_IN, t.map.button(RemoteKeys.F7))
        assertEquals(RemoteButton.ZOOM_OUT, t.map.button(RemoteKeys.F6))
        // A taught key taken by another function: swapped as well
        val m = RemoteKeyMap().teach(100, RemoteButton.UP).map.teach(101, RemoteButton.DOWN).map
        val t2 = m.teach(100, RemoteButton.DOWN)
        assertEquals(RemoteButton.UP, t2.takenFrom); assertEquals(101, t2.given)
        assertEquals(RemoteButton.DOWN, t2.map.button(100)); assertEquals(RemoteButton.UP, t2.map.button(101))
    }

    @Test
    fun `teaching without a conflict changes nothing else`() {
        val t = RemoteKeyMap().teach(100, RemoteButton.NEXT)
        assertNull(t.takenFrom); assertNull(t.given)
        assertEquals(mapOf(100 to RemoteButton.NEXT), t.map.learned)
        // The other function keeps a taught key of its own: no swap needed
        val m = RemoteKeyMap().teach(200, RemoteButton.A).map
        val t2 = m.teach(RemoteKeys.ENTER, RemoteButton.NEXT)
        assertEquals(RemoteButton.A, t2.takenFrom); assertNull(t2.given)
        assertEquals(RemoteButton.A, t2.map.button(200))
        // Nothing to give: the function had no key before
        val t3 = RemoteKeyMap().teach(RemoteKeys.ESCAPE, RemoteButton.WAYPOINT)
        assertEquals(RemoteButton.B, t3.takenFrom); assertNull(t3.given)
    }

    @Test
    fun `keys of Android can't be learned`() {
        for (code in listOf(0, 3, 4, 26, 187)) assertFalse(RemoteKeyMap.canLearn(code))
        assertTrue(RemoteKeyMap.canLearn(volumeUp))
    }
}
