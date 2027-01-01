package app.northstar.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScreenOrientationTest {
    private val landscape = ShownScreen(rotation = 0, landscape = true)

    @Test
    fun `a display that turns has followed the request`() {
        assertFalse(ShownScreen(3, landscape = false).ignoredRequest(landscape, halfTurn = false), "portrait")
        assertFalse(ShownScreen(2, landscape = true).ignoredRequest(landscape, halfTurn = true), "turned by 180°")
    }

    @Test
    fun `a narrow strip on a display that stayed is an ignored request`() {
        assertTrue(ShownScreen(0, landscape = false).ignoredRequest(landscape, halfTurn = false))
    }

    @Test
    fun `nothing changed - ignored only if a half turn was asked for`() {
        assertTrue(landscape.ignoredRequest(landscape, halfTurn = true))
        assertFalse(landscape.ignoredRequest(landscape, halfTurn = false), "was landscape already")
    }

    @Test
    fun `a display turned while the app keeps its shape leaves it as a strip`() {
        assertTrue(ShownScreen(1, landscape = true).leftBehind(landscape))
        assertTrue(ShownScreen(0, landscape = true).leftBehind(ShownScreen(3, landscape = true)))
        assertFalse(landscape.leftBehind(landscape), "nothing turned")
        assertFalse(ShownScreen(2, landscape = true).leftBehind(landscape), "turned by 180°")
        assertFalse(ShownScreen(1, landscape = false).leftBehind(landscape), "the window turned too")
    }
}
