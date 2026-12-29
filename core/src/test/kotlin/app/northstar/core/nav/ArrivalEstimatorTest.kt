package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArrivalEstimatorTest {
    private val eta = ArrivalEstimator()
    private var t = 0L

    private fun ride(mps: Double, seconds: Int, on: SurfaceGroup?) = repeat(seconds) { eta.update(mps, t, on); t += 1000 }

    @Test
    fun `before the ride the rough averages count`() {
        val hours = eta.secondsFor(SurfaceSplit(30_000.0, 50_000.0, 0.0)) / 3600
        assertEquals(2.0, hours, 1e-9)
        assertEquals(RideTime.hours(80.0, mapOf(SurfaceClass.TRAIL to 30.0, SurfaceClass.PAVED to 50.0)), hours, 1e-9)
    }

    @Test
    fun `follows the rider's own pace, each surface for itself`() {
        ride(25.0, 3600, SurfaceGroup.PAVED)
        assertTrue(eta.mps(SurfaceGroup.PAVED) in 23.0..25.0)
        assertEquals(RideTime.OFFROAD_KMH / 3.6, eta.mps(SurfaceGroup.UNPAVED), 1e-9, "asphalt says nothing about the trail")
        ride(4.0, 3600, SurfaceGroup.UNPAVED)
        assertTrue(eta.mps(SurfaceGroup.UNPAVED) in 4.0..5.0)
    }

    @Test
    fun `stops and gaps don't change the pace`() {
        ride(10.0, 600, SurfaceGroup.UNPAVED)
        val before = eta.mps(SurfaceGroup.UNPAVED)
        ride(0.0, 1800, SurfaceGroup.UNPAVED)
        t += 60_000
        ride(30.0, 1, SurfaceGroup.UNPAVED)
        assertEquals(before, eta.mps(SurfaceGroup.UNPAVED), 1e-9)
    }

    @Test
    fun `off the track and impossible speeds say nothing`() {
        ride(30.0, 600, null)
        ride(Double.NaN, 60, SurfaceGroup.PAVED)
        assertEquals(RideTime.ROAD_KMH / 3.6, eta.mps(SurfaceGroup.PAVED), 1e-9)
    }

    @Test
    fun `an old pace fades`() {
        ride(25.0, 5 * 3600, SurfaceGroup.PAVED)
        ride(12.0, 2 * 3600, SurfaceGroup.PAVED)
        assertTrue(eta.mps(SurfaceGroup.PAVED) < 14.5)
    }
}
