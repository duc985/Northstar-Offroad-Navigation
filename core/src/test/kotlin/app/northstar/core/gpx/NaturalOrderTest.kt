package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertEquals

class NaturalOrderTest {
    @Test
    fun `digits first, numbers by value, case ignored`() {
        val names = listOf("b Track", "Day 10", "2 Alps", "Day 2", "alps", "10 Pyrenees", "Day 02b", "A")
        assertEquals(listOf("2 Alps", "10 Pyrenees", "A", "alps", "b Track", "Day 2", "Day 02b", "Day 10"), names.sortedWith(NaturalOrder))
    }
}
