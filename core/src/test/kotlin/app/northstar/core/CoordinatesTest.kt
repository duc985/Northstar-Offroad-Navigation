package app.northstar.core

import kotlin.test.Test
import kotlin.test.assertEquals

class CoordinatesTest {

    @Test
    fun `plus codes match the reference encoder`() {
        assertEquals("8FVC2222+22", Coordinates.plusCode(47.0000625, 8.0000625))
        assertEquals("8FVC9G8F+6X", Coordinates.plusCode(47.365590, 8.524997))
    }

    @Test
    fun `degrees minutes seconds`() {
        assertEquals("47°21'56.1\"N  8°31'30.0\"E", Coordinates.dms(47.365590, 8.525))
        assertEquals("33°52'04.8\"S  151°12'36.0\"W", Coordinates.dms(-33.868, -151.21))
    }
}
