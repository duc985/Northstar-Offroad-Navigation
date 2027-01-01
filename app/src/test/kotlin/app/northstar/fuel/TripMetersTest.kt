package app.northstar.fuel

import app.northstar.core.TripHistory
import app.northstar.core.TripHistory.Kind
import app.northstar.testing.FakeContext
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class TripMetersTest {
    @TempDir lateinit var tmp: File

    /** One test: [TripMeters] is one object for the whole app and reads its values once. */
    @Test
    fun `only the given trips go back to 0, and the tank stays`() {
        val ctx = FakeContext(tmp)
        val prefs = ctx.getSharedPreferences("trips", 0)
        prefs.edit().putFloat("trip1Km", 111f).putFloat("trip2Km", 222f).apply()
        TripMeters.init(ctx)
        val tank = FuelTrip.state.value
        fun saved() = listOf(prefs.getFloat("trip1Km", -1f), prefs.getFloat("trip2Km", -1f))

        TripMeters.reset(emptySet())
        assertEquals(TripMeters.State(111.0, 222.0), TripMeters.state.value)
        TripMeters.reset(setOf(2))
        assertEquals(TripMeters.State(111.0, 0.0), TripMeters.state.value)
        assertEquals(listOf(111f, 0f), saved(), "kept for the next start")
        TripMeters.reset(setOf(1, 2))
        assertEquals(TripMeters.State(0.0, 0.0), TripMeters.state.value)
        assertEquals(listOf(0f, 0f), saved())
        assertEquals(tank, FuelTrip.state.value)

        // What happened, in a file of its own
        prefs.edit().putFloat("trip1Km", 7f).apply(); TripMeters.loaded()
        val log = TripHistory(File(ctx.filesDir, "trips/history.txt")).entries()
        assertEquals(listOf(Kind.START, Kind.RESET, Kind.RESET, Kind.LOADED), log.map { it.kind })
        assertEquals(listOf(111.0, 222.0, true), log[0].let { listOf(it.trip1Km, it.trip2Km, it.found) })
        assertEquals(listOf(111.0, 0.0, 222.0), log[1].let { listOf(it.trip1Km, it.trip2Km, it.was2Km) })
        assertEquals(7.0, log[3].trip1Km)
        assertEquals(log, TripLog.entries.value)

        assertOnlyRealRidesCount { TripMeters.state.value.let { listOf(it.trip1Km, it.trip2Km) } }
    }
}
