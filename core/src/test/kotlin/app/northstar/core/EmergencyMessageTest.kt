package app.northstar.core

import app.northstar.core.nav.LastFix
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

    private fun text(lat: Double, lon: Double, ageMs: Long? = null, current: Boolean = false, settling: Boolean = false, format: UnitFormat = metric) =
        EmergencyMessage.text(LastFix(lat, lon, time, 5.0, 100.0, settling), current, ageMs, format, ZoneOffset.UTC)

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
            text(30.12345, -40.54321, current = true),
        )
    }

    @Test
    fun `an old fix says so with its day, time and age`() {
        val t = text(30.0, -40.0, 200 * 60_000L, format = us)
        assertTrue(t.startsWith("SOS - my last known position:"), t)
        assertTrue("NO GPS NOW. Last GPS fix 23 Dec 2025 2:05 PM (3 h 20 min old), accuracy 16 ft" in t, t)
        assertTrue("14:05 (age unknown), accuracy 5 m" in text(30.0, -40.0, null))
    }

    @Test
    fun `a fix right after the GPS start is marked`() {
        for (current in listOf(true, false)) {
            assertTrue("GPS just started, may be far off" in text(30.0, -40.0, 0, current, settling = true))
            assertFalse("just started" in text(30.0, -40.0, 0, current))
        }
    }

    @Test
    fun `a current position fits into one SMS, every message is plain ASCII`() {
        for (format in listOf(metric, us)) for (current in listOf(true, false)) for (settling in listOf(true, false)) for (age in listOf(null, 0L, 90_000_000L)) {
            val t = text(-30.12345, -140.54321, age, current, settling, format)
            assertTrue(t.all { it == '\n' || it in ' '..'~' }, t)
            if (current && !settling) assertTrue(t.length <= 160, "${t.length}: $t")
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
