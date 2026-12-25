package app.northstar.core.overlay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TrackTapTest {
    private class L(vararg p: Pair<Double, Double>) : TrackTap.Line {
        override val mx = DoubleArray(p.size) { p[it].first }
        override val my = DoubleArray(p.size) { p[it].second }
        override val minX = mx.min(); override val maxX = mx.max(); override val minY = my.min(); override val maxY = my.max()
    }

    private val flat = L(0.0 to 0.0, 100.0 to 0.0)
    private val above = L(0.0 to 10.0, 100.0 to 10.0)

    @Test fun `a tap between two distant points hits the line`() = assertEquals(0, TrackTap.nearest(listOf(flat), 50.0, 3.0, 5.0))

    @Test fun `a tap too far away hits nothing`() {
        assertNull(TrackTap.nearest(listOf(flat), 50.0, 5.1, 5.0))
        assertNull(TrackTap.nearest(listOf(flat), 106.0, 0.0, 5.0))
        assertNull(TrackTap.nearest(emptyList(), 0.0, 0.0, 5.0))
    }

    @Test fun `inside the bounds but off the line is no hit`() =
        assertNull(TrackTap.nearest(listOf(L(0.0 to 0.0, 100.0 to 0.0, 100.0 to 100.0)), 30.0, 60.0, 5.0))

    @Test fun `the nearer of two lines wins, whatever their order`() {
        assertEquals(0, TrackTap.nearest(listOf(flat, above), 50.0, 4.0, 20.0))
        assertEquals(1, TrackTap.nearest(listOf(above, flat), 50.0, 4.0, 20.0))
    }

    @Test fun `of two lines on top of each other the one drawn last`() = assertEquals(1, TrackTap.nearest(listOf(flat, flat), 50.0, 1.0, 5.0))

    @Test fun `repeated and single points`() {
        assertEquals(0, TrackTap.nearest(listOf(L(5.0 to 5.0, 5.0 to 5.0)), 6.0, 5.0, 2.0))
        assertEquals(0, TrackTap.nearest(listOf(L(5.0 to 5.0)), 6.0, 5.0, 2.0))
    }
}
