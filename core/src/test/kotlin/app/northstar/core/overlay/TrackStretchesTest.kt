package app.northstar.core.overlay

import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrackStretchesTest {
    /** 5 km to the east along the equator: 1° = 111.2 km. */
    private val track = Track("t", listOf(TrackPoint(0.0, 0.0), TrackPoint(0.0, 0.02), TrackPoint(0.0, 0.045)))
    private fun m(lon: Double) = lon * 111_195
    private fun find(vararg on: ClosedFloatingPointRange<Double>) = TrackStretches.find(track) { _, lon -> on.any { m(lon) in it } }

    @Test
    fun `finds the part on the line`() {
        val s = find(1000.0..2500.0).single()
        assertTrue(abs(s.startM - 1000) < 20 && abs(s.endM - 2500) < 20, "$s")
    }

    @Test
    fun `whole track and nothing at all`() {
        assertTrue(find(-1.0..9000.0).single().let { it.startM == 0.0 && it.endM > track.lengthMeters - 20 })
        assertEquals(emptyList(), find())
    }

    @Test
    fun `a crossing is not a stretch`() = assertEquals(emptyList(), find(1000.0..1040.0))

    @Test
    fun `short gaps are closed, long ones not`() {
        assertEquals(1, find(1000.0..1500.0, 1540.0..2000.0).size)
        assertEquals(2, find(1000.0..1500.0, 1700.0..2000.0).size)
    }

    @Test
    fun `dots keep their places and stay on the stretch`() {
        val dots = TrackStretches.dots(track, listOf(Stretch(1010.0, 1490.0)), 100.0)
        assertEquals(listOf(1100, 1200, 1300, 1400), dots.toList().chunked(2).map { Math.round(m(it[1]) / 10).toInt() * 10 })
        // Too short for the spacing: one in the middle
        val one = TrackStretches.dots(track, listOf(Stretch(1010.0, 1110.0)), 1000.0)
        assertEquals(1060, Math.round(m(one[1])).toInt())
    }

    @Test
    fun `number of dots is limited`() {
        assertTrue(TrackStretches.dots(track, listOf(Stretch(0.0, 5000.0)), 0.001).size / 2 <= TrackStretches.MAX_DOTS + 1)
    }
}
