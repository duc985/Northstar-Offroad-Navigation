package app.northstar.core.overlay

import app.northstar.core.nav.SurfaceClass
import app.northstar.core.nav.SurfaceRun
import app.northstar.core.nav.SurfaceRunsFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SurfaceBlocksTest {
    private val runs = listOf(
        SurfaceRun(0.0, 1000.0, SurfaceClass.PAVED),
        SurfaceRun(1000.0, 1100.0, SurfaceClass.TRAIL),
        SurfaceRun(1100.0, 2000.0, SurfaceClass.PAVED),
        SurfaceRun(2000.0, 3000.0, SurfaceClass.GRAVEL),
        SurfaceRun(3000.0, 4000.0, SurfaceClass.UNKNOWN),
    )

    @Test
    fun `asphalt and unknown stretches get no blocks`() {
        assertNull(SurfaceBlocks.surfaceOf(runs, 0.0, 500.0))
        assertNull(SurfaceBlocks.surfaceOf(runs, 3000.0, 3500.0))
        assertNull(SurfaceBlocks.surfaceOf(emptyList(), 0.0, 500.0))
        assertNull(SurfaceBlocks.surfaceOf(runs, 5000.0, 5500.0), "beyond the end")
    }

    @Test
    fun `a block shows the off-road surface from a third of its stretch`() {
        assertEquals(SurfaceClass.TRAIL, SurfaceBlocks.surfaceOf(runs, 1000.0, 1050.0))
        assertEquals(SurfaceClass.TRAIL, SurfaceBlocks.surfaceOf(runs, 900.0, 1190.0))
        assertNull(SurfaceBlocks.surfaceOf(runs, 0.0, 2000.0))
        assertEquals(SurfaceClass.GRAVEL, SurfaceBlocks.surfaceOf(runs, 1000.0, 3000.0), "the longest one")
    }

    @Test
    fun `a surface color like the track's gets another shade, others stay`() {
        val trail = 0xFFD50000.toInt(); val gravel = 0xFFFFB300.toInt()
        assertEquals(trail, SurfaceBlocks.color(trail, 0xFFD500F9.toInt()))
        assertEquals(gravel, SurfaceBlocks.color(gravel, 0xFF2962FF.toInt()))
        assertNotEquals(trail, SurfaceBlocks.color(trail, trail))
        assertNotEquals(gravel, SurfaceBlocks.color(gravel, 0xFFFF6D00.toInt()))
        assertEquals(0xFF, SurfaceBlocks.color(trail, trail) ushr 24, "stays opaque")
    }

    @Test
    fun `only the part of a line on the screen counts`() {
        val out = DoubleArray(2)
        assertTrue(SurfaceBlocks.visiblePart(-1000.0, 50.0, 1100.0, 50.0, 100.0, 100.0, 0.0, out))
        assertEquals(1000 / 2100.0, out[0], 1e-9); assertEquals(1100 / 2100.0, out[1], 1e-9)
        assertTrue(SurfaceBlocks.visiblePart(10.0, 10.0, 20.0, 20.0, 100.0, 100.0, 0.0, out))
        assertEquals(listOf(0.0, 1.0), out.toList())
        assertFalse(SurfaceBlocks.visiblePart(-50.0, 40.0, 40.0, -60.0, 100.0, 100.0, 0.0, out), "passes the corner outside")
        assertFalse(SurfaceBlocks.visiblePart(-5.0, 0.0, -5.0, 100.0, 100.0, 100.0, 0.0, out))
    }

    @Test
    fun `stored runs come back the same, damaged files are refused`() {
        val text = SurfaceRunsFormat.write(runs)
        assertEquals(runs, SurfaceRunsFormat.read(text))
        for (n in 0 until text.length) assertNull(SurfaceRunsFormat.read(text.take(n))?.takeIf { it.size == runs.size }, "cut off at $n")
        for (bad in listOf("", "x", text.replace("PAVED", "ROAD"), text.replace("1100.0", "NaN"), text.replace("1100.0", "5"))) assertNull(SurfaceRunsFormat.read(bad))
    }
}
