package app.northstar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TripMarksTest {
    @Test
    fun `nothing marked is the tank`() {
        assertTrue(TripMarks().tank)
        assertEquals("Filled up", TripMarks().label)
    }

    @Test
    fun `marked trips instead of the tank, in any order`() {
        val two = TripMarks().toggled(2)
        assertFalse(two.tank)
        assertEquals(setOf(2), two.trips)
        assertEquals("Reset Trip 2", two.label)
        val both = two.toggled(1)
        assertEquals(setOf(1, 2), both.trips)
        assertEquals("Reset Trip 1 + 2", both.label)
        assertEquals("Reset Trip 1", both.toggled(2).label)
    }

    @Test
    fun `a second tap takes the mark away`() = assertEquals(TripMarks(), TripMarks().toggled(1).toggled(1))
}
