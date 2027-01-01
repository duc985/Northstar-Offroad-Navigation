package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RouteChoiceTest {
    /** Meters east and north of a place in the Atlantic. */
    private fun at(x: Double, y: Double) = TrackPoint(45 + y / 111_195.0, -30 + x / (111_195.0 * cos(45 * PI / 180)))
    private fun line(vararg p: Pair<Int, Int>) = p.map { (x, y) -> at(x.toDouble(), y.toDouble()) }
    private fun route(vararg p: Pair<Int, Int>) = Route(line(*p), emptyList())

    private val straight = route(0 to 0, 10_000 to 0)
    private val north = route(0 to 0, 3_000 to 0, 3_000 to 1_000, 7_000 to 1_000, 7_000 to 0, 10_000 to 0)

    @Test
    fun `only what is on other roads counts`() {
        assertEquals(0.0, RouteChoice.apartM(straight.points, straight.points))
        assertEquals(6_000.0, RouteChoice.apartM(straight.points, north.points), 100.0)
        assertEquals(4_000.0, RouteChoice.apartM(north.points, straight.points), 100.0)
        // The same road with other points, a little beside it
        assertEquals(0.0, RouteChoice.apartM(straight.points, line(0 to 15, 2_500 to -15, 10_000 to 10)))
    }

    @Test
    fun `the other way is the first one that is really different`() {
        assertSame(north, RouteChoice.other(straight.points, listOf(straight, north)))
        assertSame(straight, RouteChoice.other(north.points, listOf(straight, north)), "riding the second one, the best one is the other")
        assertNull(RouteChoice.other(straight.points, listOf(straight)))
        val block = route(0 to 0, 3_000 to 0, 3_000 to 100, 3_200 to 100, 3_200 to 0, 10_000 to 0)
        assertNull(RouteChoice.other(straight.points, listOf(straight, block)), "round a block only")
        val loop = route(0 to 0, 5_000 to 0, 5_000 to 1_000, 5_050 to 1_000, 5_050 to 0, 10_000 to 0)
        assertSame(straight, RouteChoice.other(loop.points, listOf(straight)), "without the loop")
    }

    @Test
    fun `computed again it stays on the chosen way`() {
        // 100 m beside it, just off the route
        val best = route(3_500 to 900, 3_500 to 0, 10_000 to 0); val along = route(3_500 to 900, 3_500 to 1_000, 7_000 to 1_000, 7_000 to 0, 10_000 to 0)
        assertSame(along, RouteChoice.like(north.points, sequenceOf(best, along)))
        assertSame(best, RouteChoice.like(straight.points, sequenceOf(best, along)))
        val back = route(3_500 to 100, 3_500 to 0, 10_000 to 0)
        assertSame(back, RouteChoice.like(straight.points, sequence { yield(back); error("not needed, and it takes seconds") }))
        assertSame(straight, RouteChoice.like(line(0 to 9_000, 9_000 to 9_000), sequenceOf(straight, north)), "nothing in common: the best one")
        val far = route(3_500 to 900, 3_500 to 1_000, 3_500 to 9_000, 3_500 to 1_000, 7_000 to 1_000, 7_000 to 0, 10_000 to 0)
        assertSame(best, RouteChoice.like(north.points + line(3_500 to 1_000, 3_500 to 9_000), sequenceOf(best, far)), "much too long")
    }

    @Test
    fun `the rest of a route begins at the rider`() {
        val t = Track("r", line(0 to 0, 4_000 to 0, 10_000 to 0))
        assertSame(t, RouteChoice.rest(t, 0.0))
        val rest = assertNotNull(RouteChoice.rest(t, 5_000.0))
        assertEquals(t.lengthMeters - 5_000, rest.lengthMeters, 1.0); assertEquals(2, rest.points.size)
        assertEquals(3, RouteChoice.rest(t, 1_000.0)!!.points.size)
        assertNull(RouteChoice.rest(t, t.lengthMeters)); assertNull(RouteChoice.rest(t, 20_000.0))
    }

    @Test
    fun `beside a line far from its points`() {
        fun on(x: Int, y: Int) = RouteChoice.isOn(straight.points, line(x to y)[0].let { GeoPoint(it.lat, it.lon) }, 60.0)
        assertTrue(on(5_003, 50)); assertFalse(on(5_003, 90)); assertFalse(on(-200, 0))
    }

    @Test
    fun `500 km are compared in a moment`() {
        val long = List(25_000) { at(it * 20.0, 0.0) }; val beside = List(25_000) { at(it * 20.0, 500.0) }
        val t0 = System.nanoTime()
        assertEquals(500_000.0, RouteChoice.apartM(long, beside), 1_000.0)
        assertTrue((System.nanoTime() - t0) / 1e9 < 3)
    }
}
