package app.northstar.core.settings

import app.northstar.core.settings.RestartHold.DOWNLOAD
import app.northstar.core.settings.RestartHold.RECORDING
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RestartHoldTest {
    @Test
    fun `nothing running, Northstar may restart`() = assertNull(RestartHold.reason(emptyList()))

    @Test
    fun `says what is running`() {
        assertEquals("A download is running", RestartHold.reason(listOf(DOWNLOAD)))
        assertEquals("A recording is running", RestartHold.reason(listOf(RECORDING)))
        assertEquals("A download and a recording are running", RestartHold.reason(listOf(RECORDING, DOWNLOAD)))
        assertEquals("A download, a recording and a replay are running", RestartHold.reason(listOf("a replay", DOWNLOAD, RECORDING)))
    }

    @Test
    fun `a map and a region at once are one download`() = assertEquals("A download is running", RestartHold.reason(listOf(DOWNLOAD, DOWNLOAD)))
}
