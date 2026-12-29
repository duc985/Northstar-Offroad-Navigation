package app.northstar.core.nav

import app.northstar.core.nav.StartZoom.Companion.OVERVIEW
import app.northstar.core.nav.StartZoom.Companion.RIDING
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartZoomTest {
    @Test fun `the first position brings the map closer, once`() {
        val z = StartZoom(remembered = false)
        assertEquals(RIDING, z.following(OVERVIEW, autoZoom = false))
        assertNull(z.following(OVERVIEW, autoZoom = false), "zoomed out later: stays")
    }

    @Test fun `a remembered level stays, also the overview's`() {
        for (level in listOf(OVERVIEW, 5, 13, 17)) {
            val z = StartZoom(remembered = true)
            assertNull(z.following(level, autoZoom = false))
            assertTrue(z.remember(level))
        }
    }

    @Test fun `a level chosen before the first position stays`() {
        for (level in listOf(6, 8, 10, 12, 16)) assertNull(StartZoom(remembered = false).following(level, autoZoom = false), "fingers, $level")
        assertNull(StartZoom(remembered = false).apply { chosen() }.following(OVERVIEW, autoZoom = false), "in and out again by button")
    }

    @Test fun `auto-zoom decides itself`() {
        val z = StartZoom(remembered = false)
        assertNull(z.following(OVERVIEW, autoZoom = true))
        assertNull(z.following(OVERVIEW, autoZoom = false), "switched off later: the level stays")
    }

    @Test fun `the untouched overview is not remembered, everything else is`() {
        val z = StartZoom(remembered = false)
        assertFalse(z.remember(OVERVIEW))
        assertTrue(z.remember(12))
        z.chosen()
        assertTrue(z.remember(OVERVIEW))
        assertTrue(StartZoom(remembered = false).apply { following(OVERVIEW, autoZoom = false) }.remember(OVERVIEW))
    }

    @Test fun `as wide as auto-zoom goes`() {
        val auto = AutoZoom()
        var t = 0L
        repeat(10) { auto.update(120.0, t); t += 1_000 }
        assertEquals(auto.zoom, RIDING)
    }
}
