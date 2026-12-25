package app.northstar.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class TracksLayerTest {
    @Test
    fun `waypoint names lose phone numbers and underscores`() {
        assertEquals("CAMPING Mirjam", TracksLayer.cleanName("CAMPING_Mirjam +386 40 262 040."))
        assertEquals("Fuel (24h)", TracksLayer.cleanName("Fuel (24h)"))
        assertEquals("", TracksLayer.cleanName(null))
        assertEquals(28, TracksLayer.cleanName("x".repeat(40)).length)
    }

    @Test
    fun `track colors are stable per file and track and differ for neighbours`() {
        assertEquals(TracksLayer.colorFor(1, 0), TracksLayer.colorFor(1, 0))
        assertNotEquals(TracksLayer.colorFor(0, 0), TracksLayer.colorFor(0, 1))
        assertNotEquals(TracksLayer.colorFor(0, 0), TracksLayer.colorFor(1, 0))
        assertEquals(TracksLayer.COLORS[0], TracksLayer.colorFor(0, 0))
    }

    @Test
    fun `a track's own color comes before the color for all tracks and the automatic one`() {
        val track = app.northstar.testing.straightTrack()
        assertEquals(3, TracksLayer.Item("a#0", track, 1, ownColor = 3).shownColor(2))
        assertEquals(2, TracksLayer.Item("a#0", track, 1).shownColor(2))
        assertEquals(1, TracksLayer.Item("a#0", track, 1).shownColor(null))
    }
}
