package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SurfaceProgressTest {
    private val runs = listOf(
        SurfaceRun(0.0, 1000.0, SurfaceClass.PAVED),
        SurfaceRun(1000.0, 1500.0, SurfaceClass.GRAVEL),
        SurfaceRun(1500.0, 2000.0, SurfaceClass.TRAIL),
        SurfaceRun(2000.0, 3000.0, SurfaceClass.UNKNOWN),
        SurfaceRun(3000.0, 4000.0, SurfaceClass.UNPAVED),
    )
    private val p = SurfaceProgress(runs)

    @Test
    fun `ridden and left by surface`() {
        assertEquals(SurfaceSplit(2000.0, 1000.0, 1000.0), p.total)
        assertEquals(SurfaceSplit(700.0, 1000.0, 0.0), p.done(1700.0, false))
        assertEquals(SurfaceSplit(1300.0, 0.0, 1000.0), p.left(1700.0, false), "unknown is a group of its own")
    }

    @Test
    fun `the other way round, ridden and left change places`() {
        assertEquals(p.left(1700.0, false), p.done(1700.0, true))
        assertEquals(p.done(1700.0, false), p.left(1700.0, true))
    }

    @Test
    fun `start, end and beyond`() {
        for (reversed in listOf(false, true)) {
            assertEquals(0.0, p.done(if (reversed) 4000.0 else 0.0, reversed).totalM)
            assertEquals(0.0, p.left(if (reversed) -5.0 else 4010.0, reversed).totalM)
        }
        assertEquals(p.total, p.left(Double.NaN, false))
        assertEquals(1000.0, p.done(1000.0, false).pavedM)
    }

    @Test
    fun `ridden and left always add up to the track`() {
        for (m in 0..4000 step 37) {
            assertEquals(4000.0, p.done(m.toDouble(), false).totalM + p.left(m.toDouble(), false).totalM, 1e-6)
            assertEquals(m.toDouble(), p.done(m.toDouble(), false).totalM, 1e-6)
        }
    }

    @Test
    fun `bar in travel direction`() {
        val bar = listOf(
            SurfaceStretch(0.0, 0.25, SurfaceGroup.PAVED), SurfaceStretch(0.25, 0.5, SurfaceGroup.UNPAVED),
            SurfaceStretch(0.5, 0.75, SurfaceGroup.UNKNOWN), SurfaceStretch(0.75, 1.0, SurfaceGroup.UNPAVED),
        )
        assertEquals(bar, p.stretches(40, false))
        assertEquals(bar.map { it.group }.reversed(), p.stretches(40, true).map { it.group })
        assertEquals(1.0, p.stretches(7, false).last().to)
    }

    @Test
    fun `nothing known`() {
        val none = SurfaceProgress(emptyList())
        assertFalse(none.known)
        assertEquals(0.0, none.left(10.0, false).totalM)
        assertTrue(none.stretches(10, false).isEmpty())
        assertFalse(SurfaceProgress(listOf(SurfaceRun(0.0, 10.0, SurfaceClass.UNKNOWN))).known)
        assertTrue(p.known)
    }

    @Test
    fun `a little unknown can be left out, much can't`() {
        assertFalse(SurfaceSplit(50.0, 47.0, 3.0).muchUnknown)
        assertTrue(SurfaceSplit(50.0, 40.0, 10.0).muchUnknown)
        assertFalse(SurfaceSplit(0.0, 0.0, 0.0).muchUnknown)
    }
}
