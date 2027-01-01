package app.northstar.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UprightLayoutTest {
    @Test
    fun `home goes round through all pages and leaves out what is turned off`() {
        fun round(apps: Boolean, upright: Boolean) = generateSequence(HomePage.RIDE) { it.next(apps, upright) }.take(4).toList()
        assertEquals(listOf(HomePage.RIDE, HomePage.FUEL, HomePage.APPS, HomePage.RIDE), round(apps = true, upright = true))
        assertEquals(listOf(HomePage.RIDE, HomePage.FUEL, HomePage.RIDE, HomePage.FUEL), round(apps = false, upright = true))
        assertEquals(listOf(HomePage.RIDE, HomePage.APPS, HomePage.RIDE, HomePage.APPS), round(apps = true, upright = false))
        assertEquals(listOf(HomePage.RIDE, HomePage.RIDE, HomePage.RIDE, HomePage.RIDE), round(apps = false, upright = false))
    }

    @Test
    fun `a page that is gone falls back to the riding page`() {
        assertEquals(HomePage.RIDE, HomePage.APPS.shown(apps = false))
        assertEquals(HomePage.FUEL, HomePage.APPS.next(apps = false, upright = true))
        // Turned to landscape on the fuel page: that is the riding dashboard there
        assertEquals(HomePage.APPS, HomePage.FUEL.next(apps = true, upright = false))
    }

    @Test
    fun `the parts fill the height exactly`() {
        for ((w, h) in listOf(601f to 940f, 540f to 940f, 412f to 880f, 800f to 1250f)) for (font in listOf(0.85f, 1f, 1.3f, 2f)) {
            val l = UprightLayout.of(w, h, 24f, font)!!
            assertEquals(h, l.map + l.strip + l.page + l.bar + 3 * UprightLayout.GAP, 0.01f)
            assertTrue(l.map >= 240f, "$w x $h at $font: map ${l.map}")
        }
    }

    @Test
    fun `tablets are wide, phones narrow`() {
        assertFalse(UprightLayout.of(540f, 940f, 0f, 1.3f)!!.narrow)
        assertTrue(UprightLayout.of(412f, 880f, 24f, 1f)!!.narrow)
    }

    @Test
    fun `three digits of speed are as large as two, except beside engine values on a small phone`() {
        fun sp(width: Float, digits: Int, engine: Boolean) = UprightLayout.of(width, 960f, 0f, 1f)!!.speedSp(digits, engine)
        for (w in listOf(360f, 393f, 432f, 617f)) for (engine in listOf(true, false)) {
            val smaller = w == 360f && engine
            assertEquals(!smaller, sp(w, 3, engine) == sp(w, 2, engine), "$w dp, engine $engine")
        }
        assertEquals(38f, sp(360f, 3, engine = true))
    }

    @Test
    fun `no dashboard in landscape and where the map would be too small`() {
        assertNull(UprightLayout.of(1097f, 590f, 0f, 1f))
        assertNull(UprightLayout.of(360f, 616f, 24f, 1f)) // small phone
        assertNull(UprightLayout.of(320f, 900f, 24f, 1f)) // split screen
    }
}
