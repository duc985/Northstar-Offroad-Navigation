package app.northstar.location

import app.northstar.core.nav.GpsFix
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** An implausible GPS altitude (4040 m at sea level after a GPS restart) does not reach the status line. */
class NavigationAltitudeTest {
    @AfterTest fun reset() = Navigation.reset()

    /** One fix a second northwards at 10 m/s from [fromS] for [seconds] s, at [alt], starting [fromM] north. */
    private fun ride(fromS: Int, seconds: Int, alt: Double, fromM: Double) {
        for (i in 0 until seconds) {
            val t = (fromS + i) * 1000L
            Navigation.onFix(GpsFix(46.0 + (fromM + i * 10.0) / 111_195.0, 14.0, 10.0, 0.0, 3.0, 1_800_000_000_000L + t, altitudeM = alt, receivedAtMs = t))
        }
    }

    @Test
    fun `the altitude after a GPS restart is held back`() {
        Navigation.reset()
        ride(0, 30, 10.0, fromM = 0.0)
        assertEquals(10.0, LocationHub.state.value?.altitudeM)
        // 20 minutes pause, then the receiver starts with a far-off altitude
        ride(1230, 30, 4042.0, fromM = 300.0)
        assertNull(LocationHub.state.value!!.altitudeM)
        assertEquals(4042.0, LocationHub.state.value!!.fix.altitudeM, "the fix keeps it (ride log)")
        ride(1260, 5, 12.0, fromM = 600.0)
        assertEquals(12.0, LocationHub.state.value?.altitudeM)
    }
}
