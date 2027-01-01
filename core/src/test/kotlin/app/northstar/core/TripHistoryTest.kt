package app.northstar.core

import app.northstar.core.TripHistory.Entry
import app.northstar.core.TripHistory.Kind
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TripHistoryTest {
    @TempDir lateinit var tmp: File
    private val utc = ZoneId.of("UTC")
    private fun start(trip1: Double, trip2: Double = 0.0, found: Boolean = true, bytes: Long = 200) = Entry(0, Kind.START, trip1, trip2, found = found, bytes = bytes)
    private fun text(e: Entry, before: Entry?) = TripHistory.text(e, before, UnitFormat(), utc)

    @Test
    fun `a trip that is 0 at a start without a reset, and why`() {
        val evening = start(4.2)
        for ((morning, why) in listOf(
            start(0.0) to "The saved value was lower.",
            start(0.0, found = false, bytes = 0) to "The saved values were gone.",
            start(0.0, found = false, bytes = 312) to "The saved values could not be read (312 bytes).",
        )) {
            assertTrue(TripHistory.lost(evening, morning))
            assertEquals("1 Jan 00:00 · Start: Trip 1 0.0 km, Trip 2 0.0 km\nLower than before without a reset. $why", text(morning, evening))
        }
    }

    @Test
    fun `nothing lost after a reset, a loaded file, a ride or at the very first start`() {
        val reset = Entry(0, Kind.RESET, 0.0, 3.0, was1Km = 4.2)
        assertFalse(TripHistory.lost(reset, start(0.0, 3.0)))
        assertFalse(TripHistory.lost(Entry(0, Kind.LOADED, 1.0, 1.0), start(1.0, 1.0)))
        assertFalse(TripHistory.lost(start(4.2), start(9.9, 0.3)))
        assertFalse(TripHistory.lost(start(4.2), start(4.2f.toDouble() - 0.001)), "rounding")
        assertFalse(TripHistory.lost(null, start(0.0, found = false, bytes = 0)))
        assertEquals("1 Jan 00:00 · Reset: Trip 1 was 4.2 km", text(reset, start(4.2, 3.0)))
    }

    @Test
    fun `kept in its file, only the newest, damaged lines left out`() {
        val f = File(tmp, "trips/history.txt")
        assertEquals(emptyList(), TripHistory(f).entries())
        for (i in 1..TripHistory.KEEP + 5) TripHistory(f).add(start(i.toDouble()).copy(timeMs = i.toLong()))
        val all = TripHistory(f).entries()
        assertEquals(TripHistory.KEEP, all.size)
        assertEquals(6L to (TripHistory.KEEP + 5L), all.first().timeMs to all.last().timeMs)
        f.appendText("\n\u0000\u0000;START\n1;START;NaN;0;0;0;true;1\n")
        assertEquals(all, TripHistory(f).entries())
        val reset = Entry(7, Kind.RESET, 0.0, 2.5, 4.2, 2.5)
        TripHistory(f).add(reset)
        assertEquals(reset, TripHistory(f).entries().last())
    }
}
