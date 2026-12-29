package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertEquals

class TrackColorsTest {
    @Test
    fun `chosen colors survive storing, broken entries are skipped`() {
        val colors = mapOf("Day 1 #2.gpx#0" to 0xFFD50000.toInt(), "a.gpx#1" to 0xFF212121.toInt())
        assertEquals(colors, TrackColors.decodeChosen(TrackColors.encodeChosen(colors)))
        assertEquals(emptyMap(), TrackColors.decodeChosen(setOf("", "xyz a.gpx#0", "ffd50000", "ffd50000 ")))
    }

    @Test
    fun `slots survive storing, unknown slots are skipped`() {
        val slots = mapOf("Day 1.gpx" to 2, "a.gpx" to 0)
        assertEquals(slots, TrackColors.decodeSlots(TrackColors.encodeSlots(slots)))
        assertEquals(emptyMap(), TrackColors.decodeSlots(setOf("3 a.gpx", "-1 b.gpx", "x c.gpx")))
    }

    @Test
    fun `files keep their slot when others come and go`() {
        val first = TrackColors.assignSlots(emptyMap(), listOf("b", "c", "d", "e"))
        assertEquals(mapOf("b" to 0, "c" to 1, "d" to 2, "e" to 0), first, "in list order at first")

        val more = TrackColors.assignSlots(first, listOf("a", "b", "c", "d", "e"))
        assertEquals(first + ("a" to 1), more, "the new file takes the slot used least")

        val fewer = TrackColors.assignSlots(more, listOf("a", "d", "e"))
        assertEquals(mapOf("a" to 1, "d" to 2, "e" to 0), fewer)
    }
}
