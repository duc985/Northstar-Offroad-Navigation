package app.northstar.location

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationTextTest {
    @Test
    fun `no GPS active while location is off`() {
        assertEquals("GPS active", notificationText(null, locationOn = true))
        assertEquals("Location is off – no GPS", notificationText(null, locationOn = false))
        assertEquals("Recording ride · 42.3 km", notificationText("Recording ride · 42.3 km", locationOn = false))
    }
}
