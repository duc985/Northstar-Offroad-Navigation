package app.northstar.core.obd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Elm327Test {

    @Test
    fun `rpm from the answer with and without spaces`() {
        assertEquals(750, Elm327.parseRpm("41 0C 0B B8 \r\r>"))
        assertEquals(750, Elm327.parseRpm("410C0BB8\r>"))
        assertEquals(750, Elm327.parseRpm("010C1\r41 0C 0B B8\r\r>")) // echo still on
    }

    @Test
    fun `coolant temperature has an offset of 40`() {
        assertEquals(83, Elm327.parseCoolant("41 05 7B\r>"))
        assertEquals(-40, Elm327.parseCoolant("41 05 00"))
    }

    @Test
    fun `voltage from ATRV and from PID 42`() {
        assertEquals(13.8, Elm327.parseVoltage("13.8V\r>")!!, 1e-9)
        assertEquals(12.4, Elm327.parseVoltage("12,4 V")!!, 1e-9)
        assertEquals(14.2, Elm327.parseVoltage("41 42 37 78")!!, 1e-9)
    }

    @Test
    fun `no data, searching and garbage give null`() {
        assertNull(Elm327.parseRpm("SEARCHING...\rNO DATA\r>"))
        assertNull(Elm327.parseRpm("41 0C 0B"))
        assertNull(Elm327.parseCoolant("UNABLE TO CONNECT"))
        assertNull(Elm327.parseVoltage("?"))
    }

    @Test
    fun `adapter banner and names`() {
        assertTrue(Elm327.isAdapterBanner("\r\rELM327 v1.5\r\r>"))
        assertTrue(Elm327.isAdapterBanner("STN1110 v4.0"))
        assertFalse(Elm327.isAdapterBanner("OK"))
        assertTrue(Elm327.isLikelyAdapterName("OBDII"))
        assertTrue(Elm327.isLikelyAdapterName("Android-Vlink"))
        assertFalse(Elm327.isLikelyAdapterName("JBL Flip 5"))
        assertTrue(Elm327.isUnknownCommand("?\r\r>"))
    }
}
