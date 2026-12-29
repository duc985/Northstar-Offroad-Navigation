package app.northstar.core.mesh

import app.northstar.core.GeoPoint
import app.northstar.core.nav.LastFix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HelpMessageTest {
    private var now = 1_800_000_000_000L
    private val place = GeoPoint(30.12345, -40.54321)
    private fun last(settling: Boolean = false) = LastFix(place.lat, place.lon, now, 4.0, null, settling, 0)
    private val min = 60_000L

    @Test
    fun `carries the place, and its age if it is old`() {
        assertEquals("Breakdown / help! 30.12345, -40.54321 [ns:sos]", HelpMessage.text(last(), true, 2_000))
        assertEquals("Breakdown / help! 30.12345, -40.54321 (3 h 20 min old) [ns:sos]", HelpMessage.text(last(), false, 200 * min))
        assertEquals("Breakdown / help! 30.12345, -40.54321 (age unknown) [ns:sos]", HelpMessage.text(last(), false, null))
        assertEquals("Breakdown / help! 30.12345, -40.54321 (may be far off) [ns:sos]", HelpMessage.text(last(true), true, 0))
        assertEquals("Breakdown / help! 30.12345, -40.54321 (35 min old, may be far off) [ns:sos]", HelpMessage.text(last(true), false, 35 * min))
        assertEquals(QuickStatus.HELP.message(), HelpMessage.text(null, false, null), "no place known: as before")
    }

    @Test
    fun `fits, and versions without the place still read it as a call for help`() {
        val longest = HelpMessage.text(LastFix(-89.12345, -179.12345, now, 4.0, null, true, 0), false, 99_999L * 24 * 60 * min)
        assertTrue(longest.toByteArray().size <= 120, longest) // text.take(200) in both directions
        // Exactly what 0.7.2 to 0.7.6.1 look for
        assertEquals("sos", Regex("""\[ns:([a-z]+)]\s*$""").find(longest)!!.groupValues[1])
    }

    @Test
    fun `is read back`() {
        for (settling in listOf(false, true)) for (age in listOf(min, 5 * min, 35 * min, 3 * 60 * min, 200 * min, 24 * 60 * min, 5 * 24 * 60 * min, null)) {
            // "less than 1 min" is read as 1 min, longer ones as rounded in the text
            val p = HelpMessage.place(HelpMessage.text(last(settling), false, age))!!
            assertEquals(HelpMessage.Place(place, age, settling), p)
        }
        assertEquals(HelpMessage.Place(place, 0, false), HelpMessage.place(HelpMessage.text(last(), true, 9_000)))
    }

    @Test
    fun `nonsense gives no place`() {
        for (t in listOf(
            QuickStatus.HELP.message(), "Breakdown / help! 91.00000, 10.00000 [ns:sos]", "Breakdown / help! 30.00000, 181.00000 [ns:sos]",
            "Breakdown / help! 30.12345, -40.54321", "Breakdown / help! 30.12345 [ns:sos]", "30.12345, -40.54321 [ns:ok]", "",
        )) assertNull(HelpMessage.place(t), t)
        assertNull(HelpMessage.place("x 30.12345, -40.54321 (some later note) [ns:sos]")!!.ageMs, "unknown note: not a current place")
        for (t in listOf("", "3", "3 h 20", "-5 min", "999999999 days", "1 min 2 h")) assertNull(LastFix.parseAge(t), t)
    }

    @Test
    fun `the rider on the map moves to the place in the message, never back in time`() {
        val ride = GroupRide { now }
        fun feed(bytes: ByteArray) = ride.onEvent(MeshProtocol.decodeFromRadio(bytes)!!)
        fun help(age: Long?) = feed(MeshFrames.textPacket(2, HelpMessage.text(last(), false, age)))!!

        val a = help(null)
        assertEquals("Breakdown / help!", a.text); assertEquals(QuickStatus.HELP, a.status); assertEquals(place, a.point)
        assertEquals(Freshness.OLD, RiderViews.of(ride.riders(), emptyList(), place, false, now).single().freshness, "unknown age is not current")

        now += min
        val known = GeoPoint(30.2, -40.5)
        feed(MeshFrames.positionPacket(2, known))
        now += 10 * min
        assertEquals(30.2, help(20 * min).point!!.lat, 1e-6, "older than what arrived before")
        assertEquals(30.2, help(null).point!!.lat, 1e-6)
        assertEquals(place, help(5 * min).point)
        assertEquals(5 * min, RiderViews.of(ride.riders(), emptyList(), place, false, now).single().ageMs)
    }
}
