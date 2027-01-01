package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RealRideTest {
    private fun fix(s: Double, speed: Double?, accuracy: Double? = 5.0, simulated: Boolean = false) =
        GpsFix(30.0, -40.0, speed, null, accuracy, 0L, simulated = simulated, receivedAtMs = (s * 1000).toLong())

    /** Second of the first fix that counts as riding. */
    private fun ridingAt(fixes: List<GpsFix>): Double? = RealRide().let { r -> fixes.firstOrNull { r.update(it) }?.let { it.receivedAtMs / 1000.0 } }

    @Test
    fun `riding off ends it after three seconds, at 1 Hz and at 10 Hz`() {
        assertEquals(13.0, ridingAt((0..30).map { fix(it.toDouble(), if (it < 10) 0.0 else 8.0) }))
        assertEquals(13.0, ridingAt((0..300).map { fix(it / 10.0, if (it < 100) 0.0 else 8.0) }))
    }

    @Test
    fun `standing, walking, single wrong speeds and a poor start of the receiver are no ride`() {
        fun never(why: String, f: (Int) -> GpsFix) = assertEquals(null, ridingAt((0..60).map(f)), why)
        never("standing") { fix(it.toDouble(), 0.3) }
        never("walking") { fix(it.toDouble(), 1.5) }
        never("no speed") { fix(it.toDouble(), null) }
        never("single wrong speeds") { fix(it.toDouble(), if (it % 3 == 0) 0.0 else 9.0) }
        never("poor accuracy") { fix(it.toDouble(), 9.0, accuracy = 60.0) }
        never("accuracy unknown") { fix(it.toDouble(), 9.0, accuracy = null) }
        never("gaps") { fix(it * 5.0, 9.0) }
    }

    @Test
    fun `the simulation doesn't end itself`() {
        val r = RealRide()
        repeat(20) { assertFalse(r.update(fix(it.toDouble(), 12.0, simulated = true))) }
    }
}
