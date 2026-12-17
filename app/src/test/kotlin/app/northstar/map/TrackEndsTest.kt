package app.northstar.map

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class TrackEndsTest {
    @Test
    fun `ends far apart stay where they are`() {
        assertContentEquals(floatArrayOf(10f, 20f, 200f, 20f), TrackEnds.place(10f, 20f, 200f, 20f, 24f, 0f))
    }

    @Test
    fun `round tour shows start and finish side by side, start left`() {
        assertContentEquals(floatArrayOf(88f, 50f, 112f, 50f), TrackEnds.place(100f, 50f, 100f, 50f, 24f, 0f))
    }

    @Test
    fun `side by side on the screen also on a rotated map`() {
        val p = TrackEnds.place(100f, 50f, 100f, 50f, 24f, 90f)
        // Turned 90° clockwise, "up" in map coordinates is "right" on the screen
        assertEquals(100f, p[0], 0.01f); assertEquals(62f, p[1], 0.01f)
        assertEquals(100f, p[2], 0.01f); assertEquals(38f, p[3], 0.01f)
        assertEquals(24f, hypot(p[2] - p[0], p[3] - p[1]), 0.01f)
    }
}
