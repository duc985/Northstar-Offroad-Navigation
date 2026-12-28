package app.northstar.core.obd

import app.northstar.core.FuelGauge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BikeDataTest {
    private val riding = BikeData(3_500, 88, 14.1, 210.0)

    @Test
    fun `reads the extras of the WunderLINQ app`() {
        val extras = mapOf<String, Any?>("rpm" to 3_500, "engineTemperature" to 88.25, "voltage" to 14.1, "fuelRange" to 210.0, "gear" to "3")
        assertEquals(riding, BikeData.of(extras::get))
    }

    @Test
    fun `what another app makes up is left out`() {
        val extras = mapOf<String, Any?>("rpm" to -5, "engineTemperature" to Double.NaN, "voltage" to "14.1", "fuelRange" to 1e12)
        assertTrue(BikeData.of(extras::get).isEmpty)
        assertTrue(BikeData.of { null }.isEmpty)
        assertTrue(BikeData.of { if (it == "rpm") 0 else null }.isEmpty) // the app without a bike
    }

    @Test
    fun `nothing received for a while - no values`() {
        val f = BikeFeed()
        assertNull(f.current(1_000))
        f.onData(riding, 1_000)
        assertEquals(riding, f.current(5_000))
        assertNull(f.current(7_000))
    }

    @Test
    fun `values repeated without the bike go away`() {
        val f = BikeFeed()
        for (t in 1_000L..20_000L step 1_000) f.onData(riding, t)
        assertNull(f.current(20_000)) // an engine never stands still like that
        f.onData(riding.copy(rpm = 3_505), 21_000)
        assertEquals(3_505, f.current(21_000)?.rpm)
        f.onDisconnected()
        f.onData(riding.copy(rpm = 3_505), 22_000)
        assertNull(f.current(22_000))
    }

    @Test
    fun `ignition on, engine off - still values that don't change`() {
        val f = BikeFeed()
        val still = BikeData(0, 20, 12.6, 210.0)
        for (t in 1_000L..60_000L step 1_000) f.onData(still, t)
        assertEquals(still, f.current(60_000))
        for (t in 61_000L..200_000L step 1_000) f.onData(still, t)
        assertNull(f.current(200_000)) // ignition off: the app goes on repeating
    }

    @Test
    fun `the bike's range replaces the estimate`() {
        val g = FuelGauge(tankL = 20.0, litersPer100Km = 5.0, sinceRefuelKm = 100.0, bikeRangeKm = 120.0)
        assertEquals(120.0, g.rangeKm)
        assertEquals(6.0, g.leftL, 1e-9)
        assertEquals(20.0, g.copy(bikeRangeKm = 900.0).leftL, 1e-9) // never more than the tank holds
    }
}
