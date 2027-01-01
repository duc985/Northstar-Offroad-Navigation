package app.northstar.fuel

import app.northstar.testing.FakeContext
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class FuelTripTest {
    @TempDir lateinit var tmp: File

    /** One test: [FuelTrip] is one object for the whole app and reads its values once. */
    @Test
    fun `range from the saved values, sensible limits, filling up`() {
        val ctx = FakeContext(tmp)
        val prefs = ctx.getSharedPreferences("fuel", 0)
        prefs.edit().putFloat("tankL", 18f).putFloat("lPer100", 4.5f).putFloat("sinceRefuelKm", 200f)
            .putFloat("todayKm", 80f).putString("day", LocalDate.now().minusDays(1).toString()).apply()
        FuelTrip.init(ctx)
        fun state() = FuelTrip.state.value
        assertEquals(200.0, state().gauge.rangeKm, 0.01) // 18 L − 9 L at 4.5 L/100 km
        assertEquals(0.0, state().todayKm, "yesterday's kilometers")

        FuelTrip.setTank(500.0); assertEquals(60.0, state().tankL)
        FuelTrip.setTank(0.0); assertEquals(1.0, state().tankL)
        assertEquals(0.0, state().gauge.rangeKm, "more used than the tank holds")
        FuelTrip.setConsumption(0.0); assertEquals(1.0, state().litersPer100Km, "never a division by zero")
        FuelTrip.setConsumption(99.0); assertEquals(20.0, state().litersPer100Km)

        FuelTrip.setTank(16.0); FuelTrip.setConsumption(5.0); FuelTrip.refuel()
        assertEquals(320.0, state().gauge.rangeKm, 0.01)
        assertEquals(listOf(16f, 5f, 0f), listOf("tankL", "lPer100", "sinceRefuelKm").map { prefs.getFloat(it, -1f) }, "kept for the next start")

        assertOnlyRealRidesCount { state().let { listOf(it.sinceRefuelKm, it.todayKm) } }
    }
}
