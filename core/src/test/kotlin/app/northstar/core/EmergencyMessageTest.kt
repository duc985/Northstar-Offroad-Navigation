package app.northstar.core

import java.time.ZoneOffset
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EmergencyMessageTest {
    private val time = 1_766_498_700_000L // 2025-12-23 14:05 UTC
    private val metric = UnitFormat()
    private val us = UnitFormat(miles = true, fahrenheit = true, clock12 = true, gallons = true)

    private fun text(lat: Double, lon: Double, trust: PositionTrust, format: UnitFormat = metric) =
        EmergencyMessage.text(lat, lon, trust, time, 5.0, format, ZoneOffset.UTC)

    @Test
    fun `current position with all formats and a link`() {
        assertEquals(
            """
            SOS - my position:
            30.12345, -40.54321
            Plus Code ${Coordinates.plusCode(30.12345, -40.54321)}
            GPS 14:05, accuracy 5 m
            https://www.google.com/maps/search/?api=1&query=30.12345,-40.54321
            """.trimIndent(),
            text(30.12345, -40.54321, PositionTrust.CURRENT),
        )
    }

    @Test
    fun `an old fix says so with its day and time`() {
        val t = text(30.0, -40.0, PositionTrust.LAST_FIX, us)
        assertTrue("NO GPS NOW. Last GPS fix 23 Dec 2:05 PM, accuracy 16 ft" in t, t)
    }

    @Test
    fun `a map position is never sold as a GPS fix`() {
        val t = text(30.0, -40.0, PositionTrust.MAP_ONLY)
        assertTrue("NO GPS FIX. Last map position, may be wrong" in t, t)
        assertFalse("14:05" in t || "accuracy" in t, t)
    }

    @Test
    fun `a current position fits into one SMS, every message is plain ASCII`() {
        for (format in listOf(metric, us)) for (trust in PositionTrust.entries) {
            val t = text(-30.12345, -140.54321, trust, format)
            assertTrue(t.all { it == '\n' || it in ' '..'~' }, t)
            if (trust == PositionTrust.CURRENT) assertTrue(t.length <= 160, "${t.length}: $t")
        }
    }

    @Test
    fun `numbers in the link keep the decimal point in every language`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertTrue(EmergencyMessage.mapLink(30.5, -40.25).endsWith("query=30.50000,-40.25000"))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `both emergency numbers are shown`() {
        assertTrue("112" in EmergencyMessage.NUMBERS && "911" in EmergencyMessage.NUMBERS)
    }
}
