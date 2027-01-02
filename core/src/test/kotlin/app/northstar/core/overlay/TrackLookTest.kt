package app.northstar.core.overlay

import app.northstar.core.gpx.GpxColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackLookTest {
    private val yellow = GpxColors.garmin("Yellow")!!

    private fun luma(c: Int) = (299 * (c shr 16 and 255) + 587 * (c shr 8 and 255) + 114 * (c and 255)) / 1000

    @Test
    fun `yellow gets a dark edge by day, all other named colors keep the white one`() {
        assertEquals(TrackLook.DARK_EDGE, TrackLook.edge(yellow, night = false))
        assertEquals(yellow, TrackLook.line(yellow, night = false))
        for (name in listOf("Red", "Green", "Blue", "Magenta", "Cyan", "DarkYellow", "LightGray", "Black")) {
            val c = GpxColors.garmin(name)!!
            assertFalse(TrackLook.isLight(c), name)
            for (night in listOf(false, true)) {
                assertEquals(TrackLook.LIGHT_EDGE, TrackLook.edge(c, night), name)
                assertEquals(c, TrackLook.line(c, night), name)
            }
        }
        assertFalse(TrackLook.isLight(0xFFFF6D00.toInt()), "orange")
    }

    @Test
    fun `opacity counts for line and edge, a light line covers its dark edge better`() {
        val red = GpxColors.garmin("Red")!!
        assertEquals(153, TrackLook.line(red, night = false, opacity = 153) ushr 24)
        assertEquals(153, TrackLook.edge(yellow, night = false, opacity = 153) ushr 24)
        assertEquals(215, TrackLook.line(yellow, night = false, opacity = 153) ushr 24)
        assertEquals(153, TrackLook.line(yellow, night = true, opacity = 153) ushr 24)
        assertEquals(255, TrackLook.line(yellow, night = false) ushr 24)
    }

    @Test
    fun `the followed track is a strong dark blue on a light edge, at night too`() {
        assertEquals(TrackLook.FOLLOWED, TrackLook.line(TrackLook.FOLLOWED, night = false))
        assertEquals(TrackLook.LIGHT_EDGE, TrackLook.edge(TrackLook.FOLLOWED, night = false))
        fun saturation(c: Int): Double {
            val parts = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)
            return 1 - parts.min().toDouble() / parts.max()
        }
        val line = NightLook.shown(TrackLook.line(TrackLook.FOLLOWED, night = true))
        val edge = NightLook.shown(TrackLook.edge(TrackLook.FOLLOWED, night = true))
        val before = NightLook.shown(TrackLook.FOLLOWED)
        assertTrue(saturation(line) > saturation(before) && luma(line) < luma(before), "stronger and darker: %06x".format(line))
        assertTrue(luma(edge) > luma(line) + 90, "light edge: %06x".format(edge))
        // See-through: the line covers its light edge, or the blue would turn pale
        assertEquals(215, TrackLook.line(TrackLook.FOLLOWED, night = true, opacity = 153) ushr 24)
        assertEquals(153, TrackLook.line(TrackLook.FOLLOWED, night = false, opacity = 153) ushr 24)
        assertEquals(153, TrackLook.edge(TrackLook.FOLLOWED, night = true, opacity = 153) ushr 24)
    }

    @Test
    fun `yellow stays light and yellowish on a black edge at night`() {
        val shown = NightLook.shown(TrackLook.line(yellow, night = true))
        assertTrue(luma(shown) > 130, "light: %06x".format(shown))
        assertTrue(luma(NightLook.shown(yellow)) < 80, "without it the line would be dark")
        val r = shown shr 16 and 255; val g = shown shr 8 and 255; val b = shown and 255
        assertTrue(r > b + 60 && g > b + 60, "yellowish: %06x".format(shown))
        assertEquals(0, luma(NightLook.shown(TrackLook.edge(yellow, night = true))), "black edge")
    }
}
