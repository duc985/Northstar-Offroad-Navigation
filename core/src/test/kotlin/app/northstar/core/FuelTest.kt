package app.northstar.core

import kotlin.test.Test
import kotlin.test.assertEquals

class FuelTest {

    @Test
    fun `gauge from tank, consumption and distance`() {
        val g = FuelGauge(tankL = 20.0, litersPer100Km = 5.0, sinceRefuelKm = 100.0)
        assertEquals(5.0, g.usedL, 1e-9)
        assertEquals(15.0, g.leftL, 1e-9)
        assertEquals(0.75, g.fraction, 1e-9)
        assertEquals(300.0, g.rangeKm, 1e-9)
    }

    @Test
    fun `empty tank does not go negative`() {
        val g = FuelGauge(tankL = 10.0, litersPer100Km = 5.0, sinceRefuelKm = 500.0)
        assertEquals(0.0, g.leftL, 1e-9)
        assertEquals(0.0, g.rangeKm, 1e-9)
    }

    @Test
    fun `odometer counts riding, not standing, gaps or jumps`() {
        val o = Odometer()
        val start = GeoPoint(51.65, 5.32)
        var t = 0L
        assertEquals(0.0, o.add(start.lat, start.lon, 10.0, t))
        // 10 s at 10 m/s north: ~100 m
        val p1 = destination(start, 0.0, 100.0)
        t += 10_000
        assertEquals(100.0, o.add(p1.lat, p1.lon, 10.0, t), 0.5)
        // Standing jitter
        t += 1000
        assertEquals(0.0, o.add(p1.lat + 0.00001, p1.lon, 0.3, t))
        // A gap of a minute
        t += 60_000
        assertEquals(0.0, o.add(p1.lat + 0.001, p1.lon, 10.0, t))
        // A jump of 5 km in one second
        t += 1000
        val far = destination(start, 90.0, 5000.0)
        assertEquals(0.0, o.add(far.lat, far.lon, 10.0, t))
    }

    @Test
    fun `tank gauge in 50 km segments, red yellow green`() {
        val g = FuelGauge(tankL = 15.0, litersPer100Km = 5.0, sinceRefuelKm = 120.0) // 300 km full, 180 km left
        val seg = g.segments()
        assertEquals(6, seg.size)
        assertEquals(listOf(FuelZone.RED, FuelZone.YELLOW, FuelZone.YELLOW, FuelZone.GREEN, FuelZone.GREEN, FuelZone.GREEN), seg.map { it.zone })
        assertEquals(listOf(1.0, 1.0, 1.0, 0.6, 0.0, 0.0), seg.map { Math.round(it.filled * 1000) / 1000.0 })
        assertEquals(FuelZone.GREEN, g.zone)
        assertEquals(FuelZone.YELLOW, g.copy(sinceRefuelKm = 160.0).zone)
        assertEquals(FuelZone.RED, g.copy(sinceRefuelKm = 255.0).zone)
    }

    @Test
    fun `tank gauge with odd, short, very long and no range`() {
        val odd = FuelGauge(10.0, 4.5, 0.0).segments() // 222 km
        assertEquals(5, odd.size)
        assertEquals(222.2, odd.last().toKm, 0.1)
        assert(odd.all { it.filled == 1.0 })
        assertEquals(listOf(FuelZone.RED), FuelGauge(2.0, 5.0, 0.0).segments().map { it.zone }) // 40 km
        assert(FuelGauge(60.0, 1.0, 0.0).segments().size <= FuelGauge.MAX_SEGMENTS)
        assertEquals(emptyList(), FuelGauge(15.0, 0.0, 0.0).segments())
        assertEquals(emptyList(), FuelGauge(0.0, 5.0, 0.0).segments())
    }
}
