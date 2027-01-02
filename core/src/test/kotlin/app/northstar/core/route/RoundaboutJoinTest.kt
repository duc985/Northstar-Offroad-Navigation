package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.MapWay
import app.northstar.core.nav.RoundaboutFinder
import app.northstar.core.nav.RoundaboutHint
import app.northstar.core.nav.TrackJoin
import app.northstar.core.nav.TurnHint
import app.northstar.core.nav.TrackRoundabouts
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Back to a track whose turn-off lies on a roundabout (a made-up one in the Atlantic, radius 15 m, traffic on the right). The
 * track comes from the west and leaves to the north-east, the rider comes back from the south, right behind the turn-off.
 */
class RoundaboutJoinTest {
    private val m = 111_195.0
    private fun pt(x: Double, y: Double) = TrackPoint(10 + y / m, -30 + x / (m * cos(10 * PI / 180)))
    /** Bearing 0 = north, clockwise. */
    private fun polar(deg: Double, r: Double) = pt(r * sin(deg * PI / 180), r * cos(deg * PI / 180))
    private fun way(p: List<TrackPoint>, vararg tags: Pair<String, String>) = MapWay(DoubleArray(p.size) { p[it].lat }, DoubleArray(p.size) { p[it].lon }, mapOf(*tags))
    private val west = 270.0; private val south = 180.0; private val northEast = 50.0; private val north = 340.0
    private val rings = RoundaboutFinder.find(
        listOf(west, south, northEast, north).map { way(listOf(polar(it, 15.0), polar(it, 300.0)), "highway" to "primary") } +
            way(ringPoints(), "highway" to "primary", "oneway" to "yes"),
    )
    private fun ringPoints(): List<TrackPoint> {
        val corners = (List(16) { it * 22.5 } + listOf(west, south, northEast, north)).distinct().sortedDescending()
        return (corners + corners.first()).map { polar(it, 15.0) }
    }

    /** Counterclockwise on the ring from one bearing to the other. */
    private fun arc(from: Double, to: Double, r: Double = 15.0): List<TrackPoint> {
        val sweep = ((from - to) % 360 + 360) % 360
        return generateSequence(0.0) { it + 5 }.takeWhile { it < sweep }.map { polar(from - it, r) }.toList() + polar(to, r)
    }
    private fun track(off: Double = 0.0) = Track("Tour", listOf(polar(west, 300.0)) + arc(west, northEast, 15.0 + off) + polar(northEast, 300.0))
    private fun alongM(t: Track, deg: Double, r: Double = 15.0) = polar(deg, r).let { TrackJoin.nearest(t, it.lat, it.lon)!!.alongM }

    /** As the router answers: up to the place, with the exits it passes on the way there. */
    private fun route(from: Double, to: Double, exit: Int): Route {
        val points = listOf(polar(from, 300.0), polar(from, 100.0)) + arc(from, to)
        return Route(points, listOf(RouteStep(2, Maneuver.ROUNDABOUT, exit = exit)))
    }
    private fun hint(r: Route) = RouteGuidance(r).hints(100.0, TrackRoundabouts(r.toTrack("r"), rings).passes)

    @Test fun `without joining, the route goes all the way round and tells the wrong exit`() {
        val r = route(south, 200.0, exit = 4)
        assertEquals(4, (assertNotNull(hint(r)).next as TurnHint).step.exit)
    }

    @Test fun `the route leaves the ring with the track, at the first exit`() {
        assertEquals(1, rings.size)
        for (off in listOf(0.0, 5.0, -4.0)) for (place in listOf(200.0, 225.0, 265.0)) {
            val t = track(off)
            val before = route(south, place, exit = 4)
            val r = RoundaboutJoin.join(before, t, reversed = false, alongM(t, place), rings)
            val h = assertNotNull(hint(r)).next as RoundaboutHint
            assertEquals(1, h.exit, "place $place, track $off m beside the road")
            assertEquals(190.0, h.distanceM, 25.0)
            // 285 m to the ring, a bit more than a third of it, 45 m behind it
            assertEquals(285.0 + 34 + 45, r.toTrack("r").lengthMeters, 16.0)
            val end = r.points.last().toGeoPoint()
            assertTrue(distanceMeters(end, polar(northEast, 60.0).toGeoPoint()) < 8)
            assertEquals(alongM(t, northEast, 60.0), r.ontoTrackM!!, 8.0)
        }
    }

    @Test fun `coming in behind the track's exit it is counted from there, not to the place`() {
        val t = track()
        val r = RoundaboutJoin.join(route(north, 225.0, exit = 1), t, false, alongM(t, 225.0), rings)
        // West, south, then north-east
        assertEquals(3, (assertNotNull(hint(r)).next as RoundaboutHint).exit)
    }

    @Test fun `the same in the other direction`() {
        val t = Track("Tour", track().points.reversed())
        val place = alongM(t, 200.0)
        val r = RoundaboutJoin.join(route(south, 200.0, exit = 4), t, true, place, rings)
        assertEquals(1, (assertNotNull(hint(r)).next as RoundaboutHint).exit)
        assertTrue(r.ontoTrackM!! < place)
    }

    @Test fun `traffic on the left goes round the other way`() {
        fun TrackPoint.mirrored() = TrackPoint(lat, -60 - lon)
        val t = Track("Tour", track().points.map { it.mirrored() })
        val ways = listOf(west, south, northEast, north).map { way(listOf(polar(it, 15.0), polar(it, 300.0)).map { p -> p.mirrored() }, "highway" to "primary") } +
            way(ringPoints().map { it.mirrored() }, "highway" to "primary", "oneway" to "yes")
        val left = RoundaboutFinder.find(ways)
        assertTrue(left.single().clockwise)
        val before = route(south, 200.0, exit = 4).let { r -> Route(r.points.map { it.mirrored() }, r.steps) }
        val r = RoundaboutJoin.join(before, t, false, polar(200.0, 15.0).mirrored().let { TrackJoin.nearest(t, it.lat, it.lon)!!.alongM }, left)
        assertEquals(1, (assertNotNull(RouteGuidance(r).hints(100.0, TrackRoundabouts(r.toTrack("r"), left).passes)).next as RoundaboutHint).exit)
    }

    @Test fun `a place shortly before the ring`() {
        val t = track()
        // Out at the western exit, to the place, and it would be a U-turn there
        val before = Route(listOf(polar(south, 300.0)) + arc(south, west) + polar(west, 45.0), listOf(RouteStep(1, Maneuver.ROUNDABOUT, exit = 3)))
        val r = RoundaboutJoin.join(before, t, false, alongM(t, west, 45.0), rings)
        assertEquals(1, (assertNotNull(hint(r)).next as RoundaboutHint).exit)
    }

    @Test fun `a track that ends on the ring gives no number`() {
        val t = Track("Tour", listOf(polar(west, 300.0)) + arc(west, 100.0))
        val r = RoundaboutJoin.join(route(south, 200.0, exit = 4), t, false, alongM(t, 200.0), rings)
        val h = assertNotNull(hint(r)).next as TurnHint
        assertEquals(Maneuver.ROUNDABOUT, h.step.maneuver); assertNull(h.step.exit)
    }

    @Test fun `once around is no U-turn, and the word for the ring stays when the route is cut before it`() {
        val t = track(); val place = alongM(t, 200.0)
        val base = route(south, 200.0, exit = 4)
        for (step in listOf(RouteStep(1, Maneuver.UTURN), RouteStep(10, Maneuver.ROUNDABOUT, exit = 7))) {
            // BRouter says so 30 m before the ring
            val before = Route(listOf(polar(south, 300.0), polar(south, 45.0)) + base.points.drop(2), listOf(step))
            val r = RoundaboutJoin.join(before, t, false, place, rings)
            assertEquals(listOf(Maneuver.ROUNDABOUT to null, Maneuver.ARRIVE to null), r.steps.map { it.maneuver to it.exit })
            assertEquals(1, (assertNotNull(hint(r)).next as RoundaboutHint).exit)
            // Without the roundabout on the route's way: no number, no U-turn
            assertEquals(Maneuver.ROUNDABOUT, (RouteGuidance(r).hints(100.0, emptyList())!!.next as TurnHint).step.maneuver)
        }
    }

    @Test fun `the number of another ring close before is not taken for this one`() {
        val t = track()
        val before = Route(listOf(polar(south, 300.0), polar(south, 45.0)) + arc(south, 200.0), listOf(RouteStep(1, Maneuver.ROUNDABOUT, exit = 2), RouteStep(2, Maneuver.ROUNDABOUT, exit = 5)))
        val r = RoundaboutJoin.join(before, t, false, alongM(t, 200.0), rings)
        assertEquals(1, (assertNotNull(hint(r)).next as RoundaboutHint).exit)
    }

    @Test fun `anywhere else the route stays as it is`() {
        val t = track()
        val r = route(south, northEast, exit = 1).let { Route(it.points + polar(northEast, 30.0), it.steps) }
        assertSame(r, RoundaboutJoin.join(r, t, false, alongM(t, northEast, 30.0), rings), "behind the ring already")
        assertSame(r, RoundaboutJoin.join(r, t, false, alongM(t, west, 200.0), rings), "long before it")
        assertSame(r, RoundaboutJoin.join(r, t, false, alongM(t, 225.0), emptyList()), "no roundabout known")
        assertNull(r.ontoTrackM)
    }

    @Test fun `the earlier numbers and turns of the route stay`() {
        val t = track()
        val base = route(south, 200.0, exit = 4)
        val before = Route(listOf(pt(-400.0, -900.0), pt(0.0, -900.0)) + base.points, listOf(RouteStep(0, Maneuver.ROUNDABOUT, exit = 2), RouteStep(1, Maneuver.LEFT), RouteStep(4, Maneuver.ROUNDABOUT, exit = 4)))
        val r = RoundaboutJoin.join(before, t, false, alongM(t, 200.0), rings)
        assertEquals(listOf(Maneuver.ROUNDABOUT to 2, Maneuver.LEFT to null, Maneuver.ROUNDABOUT to null, Maneuver.ARRIVE to null), r.steps.map { it.maneuver to it.exit })
    }
}
