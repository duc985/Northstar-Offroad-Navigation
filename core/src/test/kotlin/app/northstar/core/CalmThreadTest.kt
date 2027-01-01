package app.northstar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CalmThreadTest {
    /** When it goes on, for a thread whose ticks are late by [late] one after the other (the last value goes on). */
    private fun goesOnAt(vararg late: Long): Long {
        val c = CalmThread(1_000)
        var now = 1_000L
        for (n in 0..10_000) { now += CalmThread.TICK_MS + late[minOf(n, late.size - 1)]; if (c.tick(now)) return now - 1_000 }
        error("never")
    }

    @Test
    fun `free thread - after two ticks`() = assertEquals(300, goesOnAt(0))

    @Test
    fun `long steps while the screen is built are waited out, also after a short gap`() {
        // As measured in the slow emulator: 24 s, 3 s, 12 s
        assertEquals(24_000 + 3_000 + 12_000 + 6 * 150, goesOnAt(24_000, 3_000, 0, 12_000, 0, 0))
    }

    @Test
    fun `a device that always stutters gets its turn after five seconds`() = assertTrue(goesOnAt(400) in 5_000..5_600)

    @Test
    fun `at the latest after a minute and a half`() = assertTrue(goesOnAt(4_000) in 90_000..95_000)
}
