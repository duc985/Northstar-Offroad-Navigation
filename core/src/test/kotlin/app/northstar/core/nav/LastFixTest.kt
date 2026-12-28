package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LastFixTest {
    private val t0 = 1_800_000_000_000L
    private val saved = mutableListOf<String>()
    private val keeper = LastFixKeeper(null) { saved += it }

    /** Fix [s] seconds after the start, made-up place in the Atlantic. */
    private fun fix(s: Int, lat: Double = 30.0 + s * 0.001, simulated: Boolean = false) =
        GpsFix(lat, -40.0, 10.0, 0.0, 5.0, t0 + s * 1000L, simulated, altitudeM = 100.0, receivedAtMs = 5_000L + s * 1000L)

    @Test fun `nothing measured, nothing shown`() {
        assertNull(keeper.last)
        keeper.flush()
        assertTrue(saved.isEmpty())
    }

    @Test fun `a simulated ride neither counts nor replaces the measured position`() {
        keeper.onFix(fix(0, simulated = true), 100.0)
        assertNull(keeper.last)
        keeper.onFix(fix(1), 100.0)
        val real = keeper.last
        keeper.onFix(fix(2, lat = 60.0, simulated = true), 100.0)
        keeper.flush()
        assertEquals(real, keeper.last)
        assertEquals(1, saved.size)
    }

    @Test fun `saved at once, then every ten seconds, and when the GPS stops`() {
        for (s in 0..25) keeper.onFix(fix(s), 100.0)
        assertEquals(listOf(0, 10, 20).map { t0 + it * 1000L }, saved.map { LastFix.parse(it)!!.timeMillis })
        keeper.flush(); keeper.flush()
        assertEquals(4, saved.size)
        assertEquals(t0 + 25_000, LastFix.parse(saved.last())!!.timeMillis)
    }

    @Test fun `known again after a restart with its real age, but never as current`() {
        keeper.onFix(fix(0), 812.5)
        val again = LastFixKeeper(saved.last()) {}.last!!
        assertEquals(30.0, again.lat); assertEquals(-40.0, again.lon); assertEquals(5.0, again.accuracyM); assertEquals(812.5, again.altitudeM)
        // The monotonic clock starts at 0 with the device: it must not make an old fix look new
        assertFalse(again.current(5_000L))
        assertEquals(3 * 3_600_000L, again.ageMs(t0 + 3 * 3_600_000L, 5_000L))
    }

    @Test fun `the age in the same run does not depend on the device's clock`() {
        keeper.onFix(fix(0), null)
        val f = keeper.last!!
        assertEquals(7_000L, f.ageMs(clockMs = 0L, elapsedMs = 12_000L))
        assertTrue(f.current(14_999L)); assertFalse(f.current(15_000L))
    }

    @Test fun `a device clock behind the fix means the age is unknown`() {
        val f = LastFix(30.0, -40.0, t0, null, null, false)
        assertNull(f.ageMs(1_000_000L, 0L))
        assertEquals(0L, f.ageMs(t0 - 5_000, 0L), "a few seconds are normal")
    }

    @Test fun `the first seconds after a GPS start are marked`() {
        for (s in 0..19) { keeper.onFix(fix(s), null); assertTrue(keeper.last!!.settling, "$s s") }
        keeper.onFix(fix(20), null); assertFalse(keeper.last!!.settling)
        keeper.onFix(fix(60), null); assertTrue(keeper.last!!.settling, "after a gap")
        assertTrue(LastFix.parse(keeper.last!!.encode())!!.settling, "also after a restart")
    }

    @Test fun `without accuracy and altitude they stay unknown`() {
        val f = LastFix(-30.5, 170.25, t0, null, null, false)
        assertEquals(f, LastFix.parse(f.encode()))
    }

    @Test fun `damaged entries are no position`() {
        for (s in listOf(null, "", "x", "1;2;3", "91;0;1;;;false", "0;181;1;;;false", "NaN;0;1;;;false", "0;0;x;;;false", "0;0;1;;;maybe", "0;;1;;;false"))
            assertNull(LastFix.parse(s), "$s")
        assertNull(LastFix.parse("1;2;3;-5;NaN;false")!!.run { accuracyM ?: altitudeM })
    }

    @Test fun `ages in words`() {
        val min = 60_000L
        assertEquals(
            listOf("less than 1 min", "1 min", "59 min", "1 h", "3 h 20 min", "23 h 59 min", "1 day", "1 day", "2 days", "400 days"),
            listOf(59_999L, min, 59 * min, 60 * min, 200 * min, 1439 * min, 1440 * min, 2879 * min, 2880 * min, 400 * 1440 * min).map(LastFix::ageText),
        )
    }

    @Test
    fun `what happens here needs a fix of the last ten seconds`() {
        val fix = GpsFix(30.0, -40.0, 0.0, null, 5.0, 1_800_000_000_000L, altitudeM = null, receivedAtMs = 50_000)
        assertTrue(fix.isCurrent(50_000)); assertTrue(fix.isCurrent(59_999))
        assertFalse(fix.isCurrent(60_000)); assertFalse(fix.isCurrent(3_600_000))
    }
}
