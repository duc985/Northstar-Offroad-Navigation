package app.northstar.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GpxHeaderTest {
    private fun line(label: String? = "Drive/northstar", status: String? = null, problem: Boolean = false, busy: Boolean = false) =
        syncLine(SyncFolderUi(label, status, problem, busy, {}, {}))

    @Test
    fun `the line below the title tells folder and last sync`() {
        assertEquals("Drive/northstar", line())
        assertEquals("Drive/northstar · 2 new · 12:26", line(status = "2 new · 12:26"))
        assertEquals("Syncing …", line(status = "12:26", busy = true))
        assertEquals("No sync folder", line(label = null))
    }

    @Test
    fun `a problem is told in its own row, not in the line`() {
        assertEquals("Drive/northstar", line(status = "Sync folder can't be read", problem = true))
        assertEquals("No sync folder", line(label = null, status = "This folder can't be used", problem = true))
    }
}
