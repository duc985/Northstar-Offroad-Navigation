package app.northstar.core.route

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParkedThereTest {
    @Test
    fun `standing beside the end of the route for a while`() {
        val p = ParkedThere()
        assertFalse(p.update(50.0, 0.2, 1_000))
        assertFalse(p.update(50.0, 0.0, 20_000))
        assertTrue(p.update(50.0, 0.0, 21_000))
    }

    @Test
    fun `not a short stop, not further away`() {
        val p = ParkedThere()
        p.update(50.0, 0.0, 0)
        assertFalse(p.update(45.0, 5.0, 15_000), "rides on")
        assertFalse(p.update(40.0, 0.0, 25_000), "counts anew")
        assertFalse(p.update(90.0, 0.0, 60_000))
        assertFalse(p.update(90.0, 0.0, 120_000))
    }
}
