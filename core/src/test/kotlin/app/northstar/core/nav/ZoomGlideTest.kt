package app.northstar.core.nav

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZoomGlideTest {
    private val ms = 1_000_000L

    @Test fun `glides without jumps and ends exactly on the level`() {
        for ((from, to) in listOf(15.0 to 17, 17.0 to 14, 16.4 to 16)) {
            val g = ZoomGlide()
            assertNull(g.at(0))
            g.start(from, to, 0)
            assertEquals(to, g.target)
            var last = from; var frames = 0
            while (g.target != null) {
                val z = g.at(++frames * 33 * ms)!!
                assertTrue(abs(z - last) < 0.12, "step of ${z - last}")
                assertTrue((z - last) * (to - from) >= 0.0)
                last = z
            }
            assertEquals(to.toDouble(), last)
            assertTrue(frames * 33 in 900..1750, "${frames * 33} ms")
            assertNull(g.at(10_000 * ms))
        }
    }

    @Test fun `stopped or a clock going back`() {
        val g = ZoomGlide()
        g.start(15.0, 16, 1000 * ms)
        assertEquals(15.0, g.at(0))
        g.stop()
        assertNull(g.target); assertNull(g.at(2000 * ms))
    }
}
