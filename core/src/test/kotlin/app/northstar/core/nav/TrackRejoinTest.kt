package app.northstar.core.nav

import app.northstar.core.gpx.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** On the way back to a track: when the rider just goes on along it, the route is over. */
class TrackRejoinTest {
    private val route = Any()

    /** One position every 20 m from [from] to [to] along the track; [done]: ridden of the route. First place where it switches. */
    private fun TrackRejoin.ride(from: Int, to: Int, route: Any = this@TrackRejoinTest.route, done: (Int) -> Double?): Int? =
        (if (to >= from) from..to step 20 else from downTo to step 20).firstOrNull { update(it.toDouble(), route, done(it)) }

    @Test fun `going on at the turn-off instead of back to the nearest point`() {
        // As on the device: the way to 7490 m leads past the turn-off at 7770 m; the route turns round 610 m further on
        assertEquals(7_870, TrackRejoin(false, 7_490.0, 7_770.0).ride(7_770, 8_400) { it - 7_770.0 })
        assertEquals(2_900, TrackRejoin(true, 3_280.0, 3_000.0).ride(3_000, 2_400) { 3_000.0 - it }, "reversed")
    }

    @Test fun `back along the track to the nearest point is the route, and turning round there the track`() {
        val r = TrackRejoin(false, 7_490.0, 7_770.0)
        assertNull(r.ride(7_770, 7_490) { 7_770.0 - it })
        assertEquals(7_600, r.ride(7_500, 7_800) { null })
    }

    @Test fun `the route uses a part before the turn-off`() {
        assertNull(TrackRejoin(false, 7_770.0, 7_770.0).ride(7_000, 7_760) { it - 7_000.0 })
    }

    @Test fun `a later part of the track on the route skips nothing by itself`() {
        assertNull(TrackRejoin(false, 7_770.0, 7_770.0).ride(12_000, 13_000) { it - 12_000.0 }, "that is the way to the turn-off")
        assertEquals(12_100, TrackRejoin(false, 7_770.0, 7_770.0).ride(12_000, 13_000) { null }, "the rider goes elsewhere: along the track")
        assertNull(TrackRejoin(false, 7_770.0, 7_770.0).ride(20_000, 21_000) { null }, "that would leave out more than 10 km")
    }

    @Test fun `crossing the track, standing on it and riding beside it are nothing`() {
        val r = TrackRejoin(false, 7_490.0, 7_770.0)
        repeat(50) { assertFalse(r.update(7_800.0 + it % 3 * 8, route, null)) }
        repeat(20) { assertFalse(r.update((7_800.0 + it * 20).takeIf { _ -> it % 4 != 3 }, route, null)) }
        // Suddenly on another part of it
        assertFalse(r.update(8_000.0, route, null)); assertFalse(r.update(8_900.0, route, null))
    }

    @Test fun `off the route right on the track is enough, a road leading away from both is not`() {
        fun first(close: Boolean, onRouteTo: Double) = TrackRejoin(false, 7_490.0, 7_770.0).let { r ->
            (7_770..8_400 step 17).firstOrNull { r.update(it.toDouble(), route, (5_000.0 + it - 7_770).takeIf { _ -> it < onRouteTo }, close) }
        }
        assertEquals(7_821, first(close = true, onRouteTo = 7_810.0), "with the position that leaves the route")
        assertEquals(7_872, first(close = false, onRouteTo = 7_810.0))
        assertEquals(7_872, first(close = true, onRouteTo = 0.0), "off the route before the track was reached: maybe just crossing it")
    }

    @Test fun `computed again on the way, progress on the old route does not count`() {
        val r = TrackRejoin(false, 7_770.0, 7_770.0)
        assertNull(r.ride(12_000, 12_080) { null })
        assertTrue(r.update(12_100.0, Any(), 5_000.0))
    }

    @Test fun `a route past the turn-off`() {
        val track = buildTrack(0.0 to 10_000.0)
        val off = track.poseAt(5_000.0).let { JoinPoint(it.lat, it.lon, 5_000.0, 2_000.0) }
        fun route(vararg legs: Pair<Double, Double>): List<TrackPoint> = legs.map { TrackPoint(it.first, it.second, null) }
        val p = track.poseAt(4_720.0)
        assertTrue(LeftTrack.leadsVia(route(off.lat to off.lon - 0.02, off.lat to off.lon, p.lat to p.lon), off))
        assertFalse(LeftTrack.leadsVia(route(off.lat to off.lon - 0.02, p.lat to p.lon - 0.01, p.lat to p.lon), off))
    }
}
