package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EtaEstimatorTest {

    @Test
    fun `no estimate while standing at the start`() {
        val eta = EtaEstimator()
        eta.update(0.0, 0)
        eta.update(0.5, 1000)
        assertNull(eta.secondsFor(10_000.0))
    }

    @Test
    fun `current speed stands in during the first minute`() {
        val eta = EtaEstimator()
        eta.update(10.0, 0)
        eta.update(10.0, 1000)
        assertEquals(1000.0, eta.secondsFor(10_000.0)!!, 1e-9)
    }

    @Test
    fun `stops and gaps do not lower the average`() {
        val eta = EtaEstimator()
        var t = 0L
        repeat(121) { eta.update(10.0, t); t += 1000 } // 2 min at 10 m/s
        repeat(300) { eta.update(0.0, t); t += 1000 }  // 5 min break
        t += 60_000                                     // GPS gap
        eta.update(20.0, t)                             // gap not counted
        eta.update(0.0, t + 1000)
        assertEquals(10.0, eta.averageMps!!, 1e-9)
        assertEquals(500.0, eta.secondsFor(5000.0)!!, 1e-9)
    }

    @Test
    fun `non-finite speed is ignored`() {
        val eta = EtaEstimator()
        eta.update(Double.NaN, 0)
        eta.update(Double.NaN, 1000)
        assertNull(eta.averageMps)
    }
}
