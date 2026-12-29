package app.northstar.location

import app.northstar.core.nav.GpsFix
import app.northstar.settings.Settings
import app.northstar.testing.FakeContext
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.io.TempDir

/** What the emergency card gets: made-up places in the Atlantic. */
class LastPositionTest {
    @TempDir lateinit var tmp: File
    private val context by lazy { FakeContext(tmp) }

    @AfterTest fun reset() { Navigation.reset(); LastPosition.init(FakeContext(File(tmp, "other"))) }

    private fun fix(lat: Double, s: Int, simulated: Boolean = false) =
        Navigation.onFix(GpsFix(lat, -40.0, 0.0, null, 4.0, 1_800_000_000_000L + s * 1000L, simulated, altitudeM = null, receivedAtMs = 1_000_000L + s * 1000L))

    @Test
    fun `the middle of the map is never the last position`() {
        // A track far away was only looked at: the map remembers that place for the next start
        Settings(context).saveLastPosition(50.0, -30.0, 12)
        LastPosition.init(context)
        assertNull(LastPosition.last)
    }

    @Test
    fun `the measured position survives a simulated ride, a moved map and a restart`() {
        LastPosition.init(context)
        fix(30.0, 0)
        fix(30.001, 3)
        fix(60.0, 4, simulated = true)
        Settings(context).saveLastPosition(50.0, -30.0, 12)
        assertEquals(30.001, LastPosition.last?.lat)
        LastPosition.flush() // the GPS service ends
        LastPosition.init(context)
        assertEquals(30.001, LastPosition.last?.lat)
        assertNull(LastPosition.last?.receivedAtMs)
    }
}
