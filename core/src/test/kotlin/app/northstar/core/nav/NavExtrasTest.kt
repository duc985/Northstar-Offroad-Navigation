package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.isNight
import app.northstar.core.sunTimes
import java.time.Instant
import java.time.ZonedDateTime
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavExtrasTest {

    // ---------- sun times ----------

    private fun utc(s: String) = ZonedDateTime.parse(s).toInstant().toEpochMilli()

    @Test
    fun `sunrise and sunset in Ljubljana`() {
        // Ljubljana 46.05 N 14.51 E: 21 Jun 2026 sunrise ≈ 03:11 UTC, sunset ≈ 18:57 UTC
        val s = sunTimes(46.05, 14.51, utc("2026-06-21T12:00:00Z"))
        assertEquals(utc("2026-06-21T03:11:00Z").toDouble(), s.sunriseMs!!.toDouble(), 5 * 60_000.0)
        assertEquals(utc("2026-06-21T18:57:00Z").toDouble(), s.sunsetMs!!.toDouble(), 5 * 60_000.0)
        // 21 Dec 2026 sunrise ≈ 06:41 UTC, sunset ≈ 15:21 UTC
        val w = sunTimes(46.05, 14.51, utc("2026-12-21T12:00:00Z"))
        assertEquals(utc("2026-12-21T06:41:00Z").toDouble(), w.sunriseMs!!.toDouble(), 5 * 60_000.0)
        assertEquals(utc("2026-12-21T15:21:00Z").toDouble(), w.sunsetMs!!.toDouble(), 5 * 60_000.0)
        assertTrue(isNight(46.05, 14.51, utc("2026-12-21T17:00:00Z")))
        assertFalse(isNight(46.05, 14.51, utc("2026-12-21T12:00:00Z")))
    }

    @Test
    fun `polar day and night`() {
        assertTrue(sunTimes(69.65, 18.96, utc("2026-06-21T12:00:00Z")).polarDay) // Tromsø
        assertTrue(sunTimes(69.65, 18.96, utc("2026-12-21T12:00:00Z")).polarNight)
        assertTrue(isNight(69.65, 18.96, utc("2026-12-21T12:00:00Z")))
    }

    @Test
    fun `night far from Greenwich uses the local day`() {
        // Sydney: 20:00 UTC = 07:00 local next morning → day; 12:00 UTC = 23:00 local → night
        assertFalse(isNight(-33.87, 151.21, utc("2026-12-03T20:00:00Z")))
        assertTrue(isNight(-33.87, 151.21, utc("2026-12-03T12:00:00Z")))
        // Alaska: 08:00 UTC = 23:00 local → night; 22:00 UTC = 13:00 local → day
        assertTrue(isNight(61.22, -149.90, utc("2026-12-03T08:00:00Z")))
        assertFalse(isNight(61.22, -149.90, utc("2026-12-03T22:00:00Z")))
    }

    // ---------- GPX segment gaps ----------

    @Test
    fun `segments are joined unless the gap is large`() {
        val gpx = GpxParser.parse(
            """
            <gpx><trk><name>T</name>
              <trkseg><trkpt lat="46.0" lon="14.0"/><trkpt lat="46.001" lon="14.0"/></trkseg>
              <trkseg><trkpt lat="46.0015" lon="14.0"/><trkpt lat="46.002" lon="14.0"/></trkseg>
              <trkseg><trkpt lat="46.05" lon="14.0"/><trkpt lat="46.051" lon="14.0"/></trkseg>
            </trk></gpx>
            """.trimIndent().byteInputStream(),
        )
        assertEquals(listOf("T", "T (2)"), gpx.tracks.map { it.name })
        assertEquals(4, gpx.tracks[0].points.size) // first two segments joined (55 m gap)
    }

    // ---------- curve card in long hairpins ----------

    @Test
    fun `curve stays shown until its middle is passed`() {
        val t = buildTrack(0.0 to 500.0, 270.0 to 60.0, 180.0 to 500.0, 90.0 to 60.0, 0.0 to 500.0, step = 10.0)
        val d = CurveDetector(t, false)
        val first = d.curves.first()
        assertEquals(first, d.nextCurve(first.startM + 5))
        assertEquals(d.curves[1], d.nextCurve(first.endM + 1))
    }

    @Test
    fun `the next curve and the one after it, however far`() {
        // Two hairpins in a row, then 1.5 km straight on to a third curve
        val t = buildTrack(0.0 to 500.0, 270.0 to 60.0, 180.0 to 200.0, 90.0 to 60.0, 0.0 to 1500.0, 90.0 to 300.0, step = 10.0)
        val (a, b, c) = CurveDetector(t, false).curves
        val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
        fun at(m: Double, time: Long) = t.poseAt(m).let { p -> e.update(GpsFix(p.lat, p.lon, 10.0, null, 5.0, time)) }
        fun Hints?.curves() = listOf((this?.next as? CurveHint)?.curve, (this?.then as? CurveHint)?.curve)
        val far = at(300.0, 0L)
        assertEquals(listOf(a, b), far.hints.curves())
        assertEquals(b.startM - a.startM, far.hints!!.then!!.distanceM, 1e-9) // counted from the start of the next one
        val inside = Hints.onTrack(a.startM + 20, CurveAhead(a, 0.0), null, listOf(a, b, c), emptyList())
        assertEquals(b.startM - a.startM - 20, inside!!.then!!.distanceM, 1e-9) // in it: from the rider
        assertEquals(listOf(b, c), Hints.onTrack(b.startM - 10, CurveAhead(b, 10.0), null, listOf(a, b, c), emptyList()).curves()) // 1.5 km on
        assertEquals(listOf(c, null), Hints.onTrack(c.startM - 10, CurveAhead(c, 10.0), null, listOf(a, b, c), emptyList()).curves())
        assertNull(Hints.onTrack(0.0, null, null, emptyList(), emptyList()))
        assertNull(far.on(null, false).hints)
    }

    // ---------- along-track index ----------

    @Test
    fun `fuel stations along the track with detour`() {
        val t = buildTrack(0.0 to 10_000.0)
        val near = t.poseAt(3000.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 800.0) }
        val far = t.poseAt(6000.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 5000.0) }
        val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
        e.setTrackData(t, listOf(FuelStation(near.lat, near.lon, "OMV"), FuelStation(far.lat, far.lon, "far")), null, null)
        val p = t.poseAt(1000.0)
        val s = e.update(GpsFix(p.lat, p.lon, 10.0, 0.0, 5.0, 0))
        val f = assertNotNull(s.nextFuel)
        assertEquals("OMV", f.item.name)
        assertEquals(2000.0, f.distanceM, 10.0)
        assertEquals(800.0, f.offsetM, 10.0)

        // Reversing keeps the map data (it doesn't depend on the direction): the station is now behind → ahead from the end
        e.setTrack(t, true, emptyList())
        val q = t.poseAt(5000.0)
        val r = assertNotNull(e.update(GpsFix(q.lat, q.lon, 10.0, 180.0, 5.0, 0)).nextFuel)
        assertEquals("OMV", r.item.name)
        assertEquals(2000.0, r.distanceM, 10.0)
    }

    @Test
    fun `on the way to a fuel station no other one is the next`() {
        // Field test: 100 m before a turn the box offered a station 3.7 km off the route instead of the one ahead
        val t = buildTrack(0.0 to 2_000.0)
        val other = t.poseAt(500.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 3_700.0) }
        val end = t.poseAt(t.lengthMeters)
        val goal = FuelStation(end.lat, end.lon, "ARAL")
        val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
        e.setTrackData(t, listOf(FuelStation(other.lat, other.lon, "other"), goal), null, null)
        val p = t.poseAt(400.0)
        val s = e.update(GpsFix(p.lat, p.lon, 10.0, 0.0, 5.0, 0))
        assertEquals("other", s.nextFuel?.item?.name)
        val f = assertNotNull(s.toStation(goal).nextFuel)
        assertEquals("ARAL", f.item.name)
        assertEquals(1_600.0, f.distanceM, 10.0)
        assertEquals(0.0, f.offsetM)

        // The range counts for that one too; tight is no news to a rider who is heading there, too short is
        fun notice(rangeKm: Double, onTheWay: Boolean) = FuelNotice.of(FuelCheck.check(rangeKm, f.distanceM / 1000, 1.6, true), f, onTheWay)
        assertEquals(FuelLevel.TIGHT, notice(20.0, onTheWay = false)?.level)
        assertNull(notice(20.0, onTheWay = true))
        assertEquals(FuelLevel.SHORT, notice(1.0, onTheWay = true)?.level)
        assertNull(s.copy(match = null, nextFuel = null).toStation(goal).nextFuel)
    }

    @Test
    fun `no station ahead is only said once the track was searched`() {
        val t = buildTrack(0.0 to 10_000.0)
        val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
        fun state(sec: Int) = t.poseAt(1000.0).let { e.update(GpsFix(it.lat, it.lon, 0.0, null, 5.0, sec * 1000L)) }
        fun fuel(s: NavState) = FuelCheck.check(100.0, s.nextFuel?.let { it.distanceM / 1000 }, s.match!!.remainingM / 1000, s.fuelKnown)
        assertFalse(state(0).fuelKnown)
        assertNull(fuel(state(1)), "not searched yet: nothing to say, no \"none on track\"")
        val at = t.poseAt(3000.0)
        // This state was published before the data came: it must go on saying nothing
        val before = state(2)
        e.setTrackData(t, listOf(FuelStation(at.lat, at.lon, "OMV")), null, null)
        assertNull(fuel(before))
        assertEquals(2.0, fuel(state(3))!!.stationKm!!, 0.05)
        // Another track: unknown again, then searched without a result
        val o = buildTrack(0.0 to 5_000.0)
        e.setTrack(o, false, emptyList())
        assertFalse(state(4).fuelKnown)
        e.setTrackData(o, emptyList(), null, null)
        assertTrue(state(5).fuelKnown)
        assertNull(fuel(state(6))!!.stationKm)
    }

    // ---------- surface + obstacles ----------

    private fun way(t: Track, from: Double, to: Double, vararg tags: Pair<String, String>, offsetM: Double = 4.0): MapWay {
        val pts = generateSequence(from) { it + 25.0 }.takeWhile { it <= to }.map { d ->
            t.poseAt(d).let { destination(GeoPoint(it.lat, it.lon), 90.0, offsetM) }
        }.toList()
        return MapWay(pts.map { it.lat }.toDoubleArray(), pts.map { it.lon }.toDoubleArray(), tags.toMap())
    }

    @Test
    fun `a long map way segment is indexed along its line, cheaply and completely`() {
        // 2-point way along the whole track (3 km in one segment): every sample finds it
        val t = buildTrack(0.0 to 3000.0, step = 20.0)
        val a = destination(t.points.first().toGeoPoint(), 90.0, 4.0); val b = destination(t.points.last().toGeoPoint(), 90.0, 4.0)
        val s = TrackSurface(t, listOf(MapWay(doubleArrayOf(a.lat, b.lat), doubleArrayOf(a.lon, b.lon), mapOf("highway" to "track", "tracktype" to "grade2"))), emptyList())
        assertEquals(3.0, s.summaryKm[SurfaceClass.GRAVEL]!!, 0.03)
        // A 4° diagonal segment (damaged map): indexed in well under a second (bounding box: out of memory)
        val diag = Track("d", (0..200).map { TrackPoint(46.0 + it * 1e-4, 14.0 + it * 1e-4) })
        val long = MapWay(doubleArrayOf(44.0, 48.0), doubleArrayOf(12.0, 16.0), mapOf("highway" to "track", "tracktype" to "grade3"))
        val t0 = System.nanoTime()
        val d = TrackSurface(diag, listOf(long), emptyList())
        assertTrue((System.nanoTime() - t0) / 1e6 < 1000, "built in ${(System.nanoTime() - t0) / 1e6} ms")
        assertEquals(SurfaceClass.UNPAVED, d.surfaceAt(1000.0))
        assertEquals(0.0, d.summaryKm[SurfaceClass.UNKNOWN]!!, 0.03)
    }

    @Test
    fun `surface classes and obstacles along the track`() {
        val t = buildTrack(0.0 to 3000.0, step = 20.0)
        val ways = listOf(
            way(t, 0.0, 1000.0, "highway" to "tertiary"),
            way(t, 1000.0, 2000.0, "highway" to "track", "tracktype" to "grade2"),
            way(t, 2000.0, 2600.0, "highway" to "track", "tracktype" to "grade4"),
            // crossing road perpendicular at 500 m must not win
            MapWay(doubleArrayOf(t.poseAt(500.0).lat, t.poseAt(500.0).lat), doubleArrayOf(13.99, 14.01), mapOf("highway" to "path")),
        )
        // On their way as in the maps; the ways run 4 m beside the track
        val gate = t.poseAt(1500.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 4.0) }
        val ford = t.poseAt(2300.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 4.0) }
        val nodes = listOf(MapNode(gate.lat, gate.lon, mapOf("barrier" to "gate")), MapNode(ford.lat, ford.lon, mapOf("ford" to "fd_yes")))
        val s = TrackSurface(t, ways, nodes)
        assertEquals(SurfaceClass.PAVED, s.surfaceAt(500.0))
        assertEquals(SurfaceClass.GRAVEL, s.surfaceAt(1500.0))
        assertEquals(SurfaceClass.UNPAVED, s.surfaceAt(2300.0))
        assertEquals(SurfaceClass.UNKNOWN, s.surfaceAt(2900.0))
        assertEquals(1.0, s.summaryKm[SurfaceClass.PAVED]!!, 0.06)
        assertEquals(0.4, s.summaryKm[SurfaceClass.UNKNOWN]!!, 0.06)
        val obs = s.obstacles.onTrack.map { it.item.kind }
        assertEquals(listOf(ObstacleKind.GATE, ObstacleKind.FORD), obs)
        assertEquals(800.0, s.obstacles.nextAhead(1500.0 + 1, false, 0.0)!!.distanceM, 30.0)
        // reversed: next obstacle behind in track direction
        assertEquals(ObstacleKind.GATE, s.obstacles.nextAhead(2000.0, true, 0.0)!!.item.kind)
    }

    @Test
    fun `barriers beside the ridden way are not on the track`() {
        val t = buildTrack(0.0 to 2000.0, step = 20.0)
        val road = way(t, 0.0, 2000.0, "highway" to "tertiary")
        // cycle path beside the road, 11 m off the track
        val cyclePath = way(t, 0.0, 2000.0, "highway" to "cycleway", offsetM = 11.0)
        // side path crossing at 1000 m, with a bollard 9 m from the track
        val at = t.poseAt(1000.0)
        val crossA = destination(GeoPoint(at.lat, at.lon), 90.0, 6.0); val crossB = destination(GeoPoint(at.lat, at.lon), 90.0, 60.0)
        val cross = MapWay(doubleArrayOf(crossA.lat, crossB.lat), doubleArrayOf(crossA.lon, crossB.lon), mapOf("highway" to "path"))
        val onCross = destination(GeoPoint(at.lat, at.lon), 90.0, 9.0)
        val onCycle = t.poseAt(500.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 11.0) }
        val onRoad = t.poseAt(1500.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 4.0) }
        val nodes = listOf(
            MapNode(onCross.lat, onCross.lon, mapOf("barrier" to "bollard")),
            MapNode(onCycle.lat, onCycle.lon, mapOf("barrier" to "cycle_barrier")),
            MapNode(onRoad.lat, onRoad.lon, mapOf("barrier" to "lift_gate")),
        )
        val s = TrackSurface(t, listOf(road, cyclePath, cross), nodes)
        assertEquals(listOf("Lift gate"), s.obstacles.onTrack.map { it.item.label })
    }

    @Test
    fun `a barrier on the car park aisle along the road is not on the track`() {
        val t = buildTrack(0.0 to 2000.0, step = 20.0)
        // As paved as the road and parallel to it, 11 m beside
        val road = way(t, 0.0, 2000.0, "highway" to "tertiary", "surface" to "asphalt")
        val aisle = way(t, 900.0, 1100.0, "highway" to "service", "surface" to "smooth_paved", offsetM = 11.0)
        val atAisle = t.poseAt(1000.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 11.0) }
        val nodes = listOf(MapNode(atAisle.lat, atAisle.lon, mapOf("barrier" to "lift_gate")))
        assertEquals(emptyList(), TrackSurface(t, listOf(road, aisle), nodes).obstacles.onTrack.map { it.item.label })
    }

    @Test
    fun `a gate on the ridden way counts for a track drawn beside it and where the way ends`() {
        val t = buildTrack(0.0 to 2000.0, step = 20.0)
        // The road 6 m beside the track, split at its gate, going on as a forest track
        val road = way(t, 0.0, 1000.0, "highway" to "tertiary", offsetM = 6.0)
        val track = way(t, 1000.0, 2000.0, "highway" to "track", offsetM = 6.0)
        val gate = t.poseAt(1000.0).let { destination(GeoPoint(it.lat, it.lon), 90.0, 6.0) }
        val s = TrackSurface(t, listOf(road, track), listOf(MapNode(gate.lat, gate.lon, mapOf("barrier" to "gate"))))
        assertEquals(listOf("Gate"), s.obstacles.onTrack.map { it.item.label })
    }

    @Test
    fun `riding time from the surface`() {
        assertEquals(2.0, RideTime.hours(100.0, null), 1e-9)
        val mixed = mapOf(SurfaceClass.PAVED to 50.0, SurfaceClass.GRAVEL to 15.0, SurfaceClass.TRAIL to 15.0, SurfaceClass.UNKNOWN to 20.0)
        assertEquals(70.0 / 50 + 30.0 / 30, RideTime.hours(100.0, mixed), 1e-9)
    }

    @Test
    fun `way classification`() {
        assertEquals(SurfaceClass.PAVED, TrackSurface.classify(mapOf("highway" to "residential")))
        assertEquals(SurfaceClass.GRAVEL, TrackSurface.classify(mapOf("highway" to "unclassified", "surface" to "gravel")))
        assertEquals(SurfaceClass.UNPAVED, TrackSurface.classify(mapOf("highway" to "track")))
        assertEquals(SurfaceClass.TRAIL, TrackSurface.classify(mapOf("highway" to "path", "surface" to "asphalt")))
        assertNull(TrackSurface.classify(mapOf("waterway" to "river")))
    }

    // ---------- elevation ----------

    @Test
    fun `elevation profile counts climb with hysteresis`() {
        // 2 km up 200 m, then 1 km down 100 m, with ±1 m noise
        val base = buildTrack(0.0 to 3000.0, step = 25.0)
        val pts = base.points.mapIndexed { i, p ->
            val d = base.cumulativeMeters[i]
            val e = (if (d <= 2000) d / 10 else 200 - (d - 2000) / 10) + if (i % 2 == 0) 1.0 else -1.0
            TrackPoint(p.lat, p.lon, e)
        }
        val t = Track("e", pts)
        val prof = assertNotNull(ElevationProfile.fromGpx(t))
        assertEquals(200.0, prof.totalUpM, 15.0)
        assertEquals(100.0, prof.totalDownM, 15.0)
        val c = prof.climbAhead(1000.0, reversed = false)
        assertEquals(100.0, c.upM, 15.0); assertEquals(100.0, c.downM, 15.0)
        val r = prof.climbAhead(1000.0, reversed = true)
        assertEquals(0.0, r.upM, 10.0); assertEquals(100.0, r.downM, 15.0)
        assertTrue(prof.ahead(1000.0, false, 1000.0).size in 20..22)
        assertNull(ElevationProfile.fromGpx(base)) // no elevation in GPX
    }

    @Test
    fun `engine reports near end`() {
        val t = buildTrack(0.0 to 2000.0, step = 20.0)
        val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
        var s: NavState? = null
        for (i in 0..5) { val p = t.poseAt(1750.0 + i * 10); s = e.update(GpsFix(p.lat, p.lon, 10.0, 0.0, 5.0, i * 1000L)) }
        assertTrue(s!!.nearEnd)
    }

    // ---------- standing still ----------

    @Test
    fun `standing still holds the position against GPS jitter`() {
        val e = NavigationEngine()
        val base = GeoPoint(46.3055, 13.4171)
        val shown = (0 until 20).map { k ->
            // ±3 m jitter, speed noise below walking pace
            val p = destination(base, (k * 137.0) % 360, 3.0)
            e.update(GpsFix(p.lat, p.lon, 0.3, null, 8.0, k * 1000L)).display
        }
        assertEquals(1, shown.map { it.lat to it.lon }.distinct().size, "position moved while standing")

        // A real move (15 m) is shown at once
        val moved = destination(base, 90.0, 15.0)
        val d = e.update(GpsFix(moved.lat, moved.lon, 0.5, null, 8.0, 20_000L)).display
        assertEquals(moved.lat, d.lat, 1e-9); assertEquals(moved.lon, d.lon, 1e-9)

        // Riding: every fix is shown, nothing held
        var last: DisplayPose? = null
        for (k in 1..5) {
            val p = destination(moved, 90.0, 15.0 + k * 3.0)
            val s = e.update(GpsFix(p.lat, p.lon, 10.0, 90.0, 5.0, 20_000L + k * 1000L)).display
            assertTrue(last == null || s != last); last = s
        }
    }
}
