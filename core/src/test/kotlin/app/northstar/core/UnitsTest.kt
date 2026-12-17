package app.northstar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UnitsTest {
    private val metric = UnitFormat()
    private val imperial = UnitFormat(miles = true, fahrenheit = true)

    @Test
    fun `metric texts`() {
        assertEquals("350 m", metric.shortDistance(347.0))
        assertEquals("2.4 km", metric.shortDistance(2_380.0))
        assertEquals("12 km", metric.longDistance(12_400.0))
        assertEquals("123.4 km", metric.distance(123_400.0, 1))
        assertEquals(72, metric.speed(20.0)); assertEquals("km/h", metric.speedUnit)
        assertEquals("812 m", metric.heightText(811.6))
        assertEquals("87 °C", metric.temperature(87))
    }

    @Test
    fun `miles, feet and fahrenheit`() {
        assertEquals("330 ft", imperial.shortDistance(100.0))
        assertEquals("0.2 mi", imperial.shortDistance(320.0))
        assertEquals("1.5 mi", imperial.shortDistance(2_414.0))
        assertEquals("62 mi", imperial.longDistance(100_000.0))
        assertEquals("76.7 mi", imperial.distance(123_400.0, 1))
        assertEquals(62.137, imperial.fromKm(100.0), 0.001)
        assertEquals(45, imperial.speed(20.0)); assertEquals("mph", imperial.speedUnit)
        assertEquals("3281 ft", imperial.heightText(1000.0))
        assertEquals("189 °F", imperial.temperature(87)); assertEquals("-40 °F", imperial.temperature(-40)); assertEquals("32 °F", imperial.temperature(0))
    }

    @Test
    fun `distance and temperature are independent`() {
        val british = UnitFormat(miles = true)
        assertEquals("1.0 mi", british.longDistance(1_609.344)); assertEquals("20 °C", british.temperature(20))
    }

    @Test
    fun `automatic - the chosen measurement system wins over the country`() {
        for (c in listOf("US", "GB", "LR", "MM", "us")) assertTrue(UnitFormat.usesMiles(null, c), c)
        for (c in listOf("DE", "NL", "NO", "CA", "")) assertFalse(UnitFormat.usesMiles(null, c), c)
        assertFalse(UnitFormat.usesMiles("metric", "US"))
        assertTrue(UnitFormat.usesMiles("uksystem", "DE")); assertTrue(UnitFormat.usesMiles("ussystem", "DE"))
    }
}
