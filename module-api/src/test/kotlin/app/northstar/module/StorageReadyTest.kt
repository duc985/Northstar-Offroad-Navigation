package app.northstar.module

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StorageReadyTest {
    @Test
    fun `waits until it is ready`() {
        var asked = 0
        assertTrue(awaitReady(5_000, 1) { ++asked == 4 })
        assertEquals(4, asked)
    }

    @Test
    fun `gives up after the longest wait`() = assertFalse(awaitReady(20, 1) { false })
}
