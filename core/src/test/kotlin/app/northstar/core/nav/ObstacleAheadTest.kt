package app.northstar.core.nav

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ObstacleAheadTest {
    private fun o(kind: ObstacleKind, n: Int) = Obstacle(kind, 30.0 + n, -40.0, "$kind $n")
    private val ford = o(ObstacleKind.FORD, 1)
    private val gate = o(ObstacleKind.GATE, 2)
    private val barrier = o(ObstacleKind.BARRIER, 3)
    private val track = listOf(OnTrack(ford, 1000.0, 0.0), OnTrack(gate, 3000.0, 0.0), OnTrack(barrier, 5000.0, 0.0))

    private fun ObstacleAhead.nextItems() = next.map { it.item to it.distanceM }

    @Test fun `ahead with the ones after it`() {
        val a = track.seenFrom(ford, 800.0, false)!!
        assertEquals(200.0, a.aheadM)
        assertEquals(listOf(gate to 2200.0, barrier to 4200.0), a.nextItems())
    }

    @Test fun `reversed the order turns around`() {
        val a = track.seenFrom(gate, 4000.0, true)!!
        assertEquals(1000.0, a.aheadM)
        assertEquals(listOf(ford to 3000.0), a.nextItems())
    }

    @Test fun `behind the rider is negative, next are only those still ahead`() {
        val a = track.seenFrom(ford, 4000.0, false)!!
        assertEquals(-3000.0, a.aheadM)
        assertEquals(listOf(barrier to 1000.0), a.nextItems())
    }

    @Test fun `passed twice - the pass still ahead counts`() {
        val twice = track + OnTrack(ford, 7000.0, 0.0)
        assertEquals(3000.0, twice.seenFrom(ford, 4000.0, false)!!.aheadM)
        assertEquals(-500.0, twice.seenFrom(ford, 7500.0, false)!!.aheadM)
    }

    @Test fun `at most as many as asked, none for an unknown obstacle`() {
        assertEquals(1, track.seenFrom(ford, 0.0, false, count = 1)!!.next.size)
        assertNull(track.seenFrom(o(ObstacleKind.GATE, 9), 0.0, false))
    }
}
