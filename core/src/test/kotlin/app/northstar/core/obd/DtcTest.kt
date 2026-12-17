package app.northstar.core.obd

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DtcTest {
    @Test
    fun `codes from a CAN answer`() {
        assertEquals(listOf("P0133", "P0301"), Dtc.parse("43 02 01 33 03 01 \r\r>", true))
        assertEquals(emptyList(), Dtc.parse("4300\r\r>", true))
        assertEquals(listOf("P0133"), Dtc.parse("43 01 01 33 00 00 00\r>", true), "padded frame: only the counted code")
        assertEquals(listOf("P0301"), Dtc.parse("03\r43 00\r43 01 03 01\r>", true), "echo, two control units")
        assertEquals(listOf("C0300", "B1234", "U0121"), Dtc.parse("43 03 43 00 92 34 C1 21\r>", null))
    }

    @Test
    fun `a long CAN answer in numbered lines`() {
        assertEquals(
            listOf("P0101", "P0102", "P0103", "P0104"),
            Dtc.parse("SEARCHING...\r00A \r0: 43 04 01 01 01 02 \r1: 01 03 01 04 00 00 00\r\r>", true),
        )
        assertNull(Dtc.parse("00A\r0:430401010102\r>", true), "cut off")
    }

    @Test
    fun `codes from the older protocols`() {
        assertEquals(listOf("P0133"), Dtc.parse("43 01 33 00 00 00 00\r>", false))
        assertEquals(listOf("P0101", "P0102", "P0103", "P0104"), Dtc.parse("43010101020103\r43010400000000\r>", null))
        assertEquals(emptyList(), Dtc.parse("43 00 00 00 00 00 00\r>", null))
    }

    @Test
    fun `no answer is not the same as no codes, garbage never throws`() {
        assertEquals(emptyList(), Dtc.parse("NO DATA\r\r>", true))
        for (a in listOf("", ">", "UNABLE TO CONNECT", "?", "STOPPED", "41 0C 0B B8", "7F 03 11", "43", "BUS INIT: ERROR")) assertNull(Dtc.parse(a, null), a)
        val rnd = Random(7)
        val chars = "0123456789ABCDEF:43 \r\n>NODATA"
        repeat(20_000) { Dtc.parse(String(CharArray(rnd.nextInt(60)) { chars.random(rnd) }), listOf(null, true, false).random(rnd)) }
    }

    @Test
    fun `protocol and clearing`() {
        assertEquals(true, Dtc.isCan("A6\r\r>")); assertEquals(true, Dtc.isCan("8")); assertEquals(false, Dtc.isCan("A5\r>"))
        assertNull(Dtc.isCan("?")); assertNull(Dtc.isCan("A0")); assertNull(Dtc.isCan(""))
        assertTrue(Dtc.isCleared("44 \r\r>")); assertTrue(Dtc.isCleared("04\r44\r44\r>"))
        assertFalse(Dtc.isCleared("7F 04 22\r>")); assertFalse(Dtc.isCleared("NO DATA"))
    }

    @Test
    fun `texts and codes without one`() {
        assertEquals(mapOf("P0301" to "Misfire"), Dtc.texts("""{"p0301": "Misfire", "x": 3}"""))
        assertTrue("service manual" in Dtc.generic("P1234")); assertTrue("No description" in Dtc.generic("P0999"))
    }

    /** Engine on at 0, one reading a second; returns the seconds at which the codes were read. */
    private fun DtcMonitor.run(seconds: IntRange, rpm: (Int) -> Int? = { 1500 }, codes: (Int) -> List<String>?): List<Int> = seconds.filter { t ->
        onRpm(rpm(t), t * 1000L)
        due(t * 1000L).also { if (it) onCodes(codes(t), t * 1000L) }
    }

    @Test
    fun `first check after two minutes of running, then every three`() {
        assertEquals(listOf(120, 300, 480), DtcMonitor().run(0..500) { emptyList() })
        // Stalled after 100 s: the two minutes start again; a few missing answers don't matter
        assertEquals(listOf(221), DtcMonitor().run(0..250, rpm = { if (it == 100) 0 else if (it in 150..155) null else 1500 }) { emptyList() })
        assertEquals(emptyList(), DtcMonitor().run(0..600, rpm = { 250 }) { emptyList() }, "cranking is not running")
    }

    @Test
    fun `a fault counts when seen twice in a row`() {
        val m = DtcMonitor()
        assertEquals(listOf(120), m.run(0..170) { listOf("P0301") })
        assertEquals(emptyList(), m.confirmed, "seen once")
        assertEquals(listOf(180), m.run(171..200) { listOf("P0301", "P0562") })
        assertEquals(listOf("P0301"), m.confirmed, "the second one is new")
        m.run(201..250) { null }
        assertEquals(listOf("P0301"), m.confirmed, "no answer changes nothing")
        m.disconnected()
        assertEquals(listOf("P0301"), m.confirmed)

        val once = DtcMonitor()
        var n = 0
        once.run(0..2000) { if (n++ == 1) listOf("U0100") else emptyList() }
        assertTrue(n > 5); assertEquals(emptyList(), once.confirmed, "a single sighting never shows")
    }

    @Test
    fun `cleared - gone at once, back only after two more sightings`() {
        val m = DtcMonitor()
        m.run(0..200) { listOf("P0301") }
        assertEquals(listOf("P0301"), m.confirmed)
        m.cleared(200_000)
        assertEquals(emptyList(), m.confirmed)
        assertEquals(listOf(260, 320), m.run(201..330) { listOf("P0301") })
        assertEquals(listOf("P0301"), m.confirmed)
    }
}
