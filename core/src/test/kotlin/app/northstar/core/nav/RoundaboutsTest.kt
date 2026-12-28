package app.northstar.core.nav

import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A made-up roundabout in the Atlantic: radius 15 m, roads to the south, east, north and west. */
class RoundaboutsTest {
    private val m = 111_195.0
    private fun pt(x: Double, y: Double) = TrackPoint(10 + y / m, -30 + x / (m * cos(10 * PI / 180)), null)
    private fun way(points: List<Pair<Double, Double>>, vararg tags: Pair<String, String>) = points.map { pt(it.first, it.second) }.let { p -> MapWay(DoubleArray(p.size) { p[it].lat }, DoubleArray(p.size) { p[it].lon }, mapOf(*tags)) }
    /** Bearing 0 = north, clockwise. */
    private fun polar(deg: Double, r: Double) = r * sin(deg * PI / 180) to r * cos(deg * PI / 180)
    private fun ring(clockwise: Boolean = false, r: Double = 15.0) = way((0..16).map { polar((if (clockwise) 1 else -1) * it * 22.5, r) }, "highway" to "primary", "oneway" to "yes")
    private fun road(deg: Double, kind: String = "primary", vararg more: Pair<String, String>) = way(listOf(polar(deg, 15.0), polar(deg, 200.0)), "highway" to kind, *more)
    private val cross = listOf(180.0, 90.0, 0.0, 270.0)

    private fun track(from: Double, to: Double, off: Double = 0.0, r: Double = 15.0): Track {
        val step = 10.0; val sweep = ((from - to) % 360 + 360) % 360
        val arc = generateSequence(0.0) { it + step }.takeWhile { it <= sweep }.map { polar(from - it, r) }.toList()
        return Track("t", (listOf(polar(from, 200.0)) + arc + polar(to, 200.0)).map { pt(it.first + off, it.second) })
    }
    private fun passes(t: Track, ways: List<MapWay>, reversed: Boolean = false) = TrackRoundabouts(t, RoundaboutFinder.find(ways), reversed).passes

    @Test fun `counts the exits from the way in`() {
        val ways = cross.map { road(it) } + ring()
        assertEquals(listOf<Int?>(1), passes(track(180.0, 90.0), ways).map { it.exit })
        assertEquals(listOf<Int?>(2), passes(track(180.0, 0.0), ways).map { it.exit })
        assertEquals(listOf<Int?>(3), passes(track(180.0, 270.0), ways).map { it.exit })
        assertEquals(listOf<Int?>(3), passes(track(90.0, 180.0), ways).map { it.exit })
    }

    @Test fun `reversed the other exit counts`() {
        val ways = cross.map { road(it) } + ring()
        assertEquals(listOf<Int?>(3), passes(track(180.0, 90.0), ways, reversed = true).map { it.exit })
    }

    @Test fun `traffic on the left goes clockwise`() {
        val ways = cross.map { road(it) } + ring(clockwise = true)
        val p = passes(Track("t", listOf(polar(180.0, 200.0), polar(180.0, 15.0), polar(270.0, 15.0), polar(270.0, 200.0)).map { pt(it.first, it.second) }), ways).single()
        assertTrue(p.roundabout.clockwise); assertEquals(1, p.exit)
    }

    @Test fun `tracks and closed roads don't count, one-way roads only where they lead out`() {
        val ways = listOf(road(180.0), road(135.0, "track"), road(112.5, "primary", "access" to "private"), road(90.0, "primary", "oneway" to "-1"), road(0.0), ring())
        assertEquals(1, passes(track(180.0, 0.0), ways).single().exit)
    }

    @Test fun `the same way from several map tiles counts once`() {
        val ways = cross.map { road(it) } + ring()
        assertEquals(1, RoundaboutFinder.find(ways + ways).size)
        assertEquals(2, passes(track(180.0, 0.0), ways + ways).single().exit)
    }

    @Test fun `ways cut at the edge of a map tile are no roads of their own`() {
        // The ring once more, cut between two of its points; the road east as well, once with a point 0.1 m off
        val half = way((0..7).map { polar(-it * 22.5, 15.0) } + polar(-163.0, 14.85), "highway" to "primary", "oneway" to "yes")
        val cutRoad = way(listOf(polar(90.0, 15.0), polar(90.0, 24.0)), "highway" to "primary")
        val shifted = road(0.0).let { w -> MapWay(w.lats.map { it + 1e-6 }.toDoubleArray(), w.lons, w.tags) }
        val ways = listOf(half, cutRoad, shifted) + cross.map { road(it) } + ring()
        assertEquals(1, RoundaboutFinder.find(ways).size)
        assertEquals(4, RoundaboutFinder.find(ways).single().arms.size)
        assertEquals(3, passes(track(180.0, 270.0), ways).single().exit)
    }

    @Test fun `both carriageways of a road are one exit`() {
        val east = listOf(90.0, 67.5).map { way(listOf(polar(it, 15.0), polar(79.0, 35.0), polar(79.0, 200.0)), "highway" to "primary") }
        assertEquals(2, passes(track(180.0, 0.0), listOf(road(180.0), road(0.0), ring()) + east).single().exit)
    }

    @Test fun `the engine shows the roundabout instead of its bends`() {
        val t = track(180.0, 270.0); val ways = cross.map { road(it) } + ring()
        val e = NavigationEngine(); e.setTrack(t, false, emptyList())
        fun at(m: Double, time: Long) = t.poseAt(m).let { e.update(GpsFix(it.lat, it.lon, 10.0, 0.0, 4.0, time, false, 10.0, time)) }
        assertNotNull(at(50.0, 1_000).nextCurve)
        e.setTrackData(t, emptyList(), TrackSurface(t, ways, emptyList(), RoundaboutFinder.find(ways)), null)
        val s = at(60.0, 2_000)
        assertEquals(3, assertNotNull(s.nextRoundabout).pass.exit); assertEquals(null, s.nextCurve)
        assertEquals(115.0, s.nextRoundabout.distanceM, 6.0)
        assertTrue(s.nextRoundabout.isFirst(null))
        assertEquals(null, at(t.lengthMeters - 60, 3_000).nextRoundabout)
    }

    @Test fun `a track a few metres beside the map or straight across still counts`() {
        val ways = cross.map { road(it) } + ring()
        assertEquals(3, passes(track(180.0, 270.0, off = 6.0), ways).single().exit)
        assertEquals(2, passes(Track("t", listOf(pt(0.0, -200.0), pt(0.0, 200.0))), ways).single().exit)
    }

    @Test fun `a bridge over it, a road past it and the start in it are none`() {
        val ways = listOf(road(180.0), road(0.0), ring())
        assertEquals(emptyList(), passes(Track("t", listOf(pt(-200.0, 0.0), pt(200.0, 0.0))), ways))
        assertEquals(emptyList(), passes(Track("t", listOf(pt(-200.0, 45.0), pt(200.0, 45.0))), ways))
        assertEquals(emptyList(), passes(Track("t", listOf(pt(0.0, 0.0), pt(0.0, 200.0))), ways))
    }

    @Test fun `two roads too close together give no number`() {
        val ways = listOf(road(180.0), road(0.0), way(listOf(polar(337.5, 15.0), polar(343.0, 35.0), polar(343.0, 200.0)), "highway" to "primary"), ring())
        assertEquals(null, passes(track(180.0, 351.5), ways).single().exit)
        assertEquals(1, passes(track(180.0, 0.0), ways).single().exit)
        assertEquals(2, passes(track(180.0, 343.0), ways).single().exit)
    }

    @Test fun `a block of one-way streets is no roundabout`() {
        val block = way(listOf(0.0 to 0.0, 40.0 to 0.0, 40.0 to 40.0, 0.0 to 40.0, 0.0 to 0.0), "highway" to "residential", "oneway" to "yes")
        val long = way(listOf(0.0 to 0.0, 120.0 to 0.0, 125.0 to 5.0, 120.0 to 10.0, 0.0 to 10.0, -5.0 to 5.0, 0.0 to 0.0), "highway" to "primary", "oneway" to "yes")
        assertEquals(0, RoundaboutFinder.find(listOf(block)).size)
        assertEquals(0, RoundaboutFinder.find(listOf(long)).size)
    }

    @Test fun `any map data is survived`() {
        val rnd = Random(1)
        repeat(2000) {
            val ways = List(rnd.nextInt(12)) { way(List(rnd.nextInt(9)) { rnd.nextInt(5) * 10.0 to rnd.nextInt(5) * 10.0 }, "highway" to "primary", "oneway" to listOf("yes", "-1", "no").random(rnd)) }
            passes(Track("t", List(2 + rnd.nextInt(6)) { pt(rnd.nextDouble(-90.0, 90.0), rnd.nextDouble(-90.0, 90.0)) }), ways)
        }
    }
}
