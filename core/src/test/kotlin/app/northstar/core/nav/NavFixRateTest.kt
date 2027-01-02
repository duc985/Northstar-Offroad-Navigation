package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Receivers with 5–10 fixes a second: smoother arrow, same decisions as at 1 Hz. */
class NavFixRateTest {

    private val start = GeoPoint(46.0, 14.5)

    /** Fixes every [stepMs] on a straight line (bearing 30°) at [speed] m/s. */
    private fun straight(stepMs: Long, speed: Double, n: Int) = (0 until n).map { i ->
        val p = destination(start, 30.0, speed * i * stepMs / 1000.0)
        GpsFix(p.lat, p.lon, speed, 30.0, 5.0, i * stepMs)
    }

    @Test
    fun `fix rate is detected from the fixes`() {
        for ((stepMs, expected) in listOf(1000L to 1.0, 200L to 0.2, 100L to 0.1)) {
            val e = NavigationEngine()
            val s = straight(stepMs, 10.0, 20).map(e::update).last()
            assertEquals(expected, s.fixIntervalS, 1e-9, "fixes every $stepMs ms")
        }
    }

    @Test
    fun `at 10 Hz the arrow is predicted to the next fix, not a second ahead`() {
        val fixes = straight(100L, 15.0, 30)
        val e = NavigationEngine()
        val states = fixes.map(e::update)
        for (i in 10 until fixes.size - 1) {
            val p = states[i].predicted
            val miss = distanceMeters(GeoPoint(p.lat, p.lon), GeoPoint(fixes[i + 1].lat, fixes[i + 1].lon))
            assertTrue(miss < 0.05, "fix $i: predicted ${"%.2f".format(miss)} m off the next position")
        }
    }

    @Test
    fun `at 10 Hz the predicted position follows a roundabout`() {
        val radius = 15.0; val speed = 5.5
        val stepDeg = Math.toDegrees(speed / radius) / 10.0
        val fixes = (0 until 60).map { i ->
            val a = i * stepDeg
            val p = destination(start, a, radius)
            GpsFix(p.lat, p.lon, speed, (a + 90.0) % 360.0, 5.0, i * 100L)
        }
        val e = NavigationEngine()
        val states = fixes.map(e::update)
        for (i in 10 until fixes.size - 1) {
            val p = states[i].predicted
            val miss = distanceMeters(GeoPoint(p.lat, p.lon), GeoPoint(fixes[i + 1].lat, fixes[i + 1].lon))
            assertTrue(miss < 0.05, "fix $i: predicted ${"%.2f".format(miss)} m off the next position")
        }
    }

    @Test
    fun `off-track at 10 Hz takes as long as at 1 Hz`() {
        val t = buildTrack(0.0 to 3000.0, start = start)
        fun firstOffTrackMs(stepMs: Long): Long? {
            val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
            var ms = 0L
            while (ms <= 10_000L) {
                val on = t.poseAt(1000.0 + 10.0 * ms / 1000.0)
                val p = destination(GeoPoint(on.lat, on.lon), 90.0, 70.0) // 70 m beside the track, riding along it
                if (assertNotNull(e.update(GpsFix(p.lat, p.lon, 10.0, 0.0, 5.0, ms)).match).offTrack) return ms
                ms += stepMs
            }
            return null
        }
        val oneHz = assertNotNull(firstOffTrackMs(1000L))
        val tenHz = assertNotNull(firstOffTrackMs(100L))
        assertEquals(4_000L, oneHz)
        assertTrue(tenHz in 3_900L..4_200L, "10 Hz: off-track after $tenHz ms")
    }

    @Test
    fun `a track started 700 m away is off track from the first fix, whatever came before`() {
        val t = buildTrack(0.0 to 3000.0, start = start)
        val p = destination(t.poseAt(1000.0).let { GeoPoint(it.lat, it.lon) }, 90.0, 700.0)
        // When the fixes before the start came: at 1 Hz, fast, and right after the app's start, where they wait for the busy
        // main thread and arrive together – the receiver looks fast then, and not every fix a second apart decides
        val before = mapOf(
            "1 Hz" to List(10) { it * 1000L }, "5 Hz" to List(12) { it * 200L }, "10 Hz" to List(14) { it * 100L },
            "app start" to listOf(0L, 20L, 40L, 60L, 1_010L),
        )
        for ((name, times) in before) for (gap in listOf(100L, 200L, 950L, 1000L)) {
            val e = NavigationEngine()
            times.forEach { e.update(GpsFix(p.lat, p.lon, 0.0, null, 5.0, it)) }
            e.setTrack(t, false, emptyList())
            for (i in 1..8) {
                val s = e.update(GpsFix(p.lat, p.lon, 0.0, null, 5.0, times.last() + i * gap))
                assertTrue(assertNotNull(s.match).offTrack, "$name, then every $gap ms: fix $i")
                assertNull(s.hints, "$name, then every $gap ms: fix $i")
            }
        }
    }

    @Test
    fun `a followed track whose file changed stays off track`() {
        val t = buildTrack(0.0 to 3000.0, start = start)
        fun beside(m: Double) = destination(t.poseAt(1000.0).let { GeoPoint(it.lat, it.lon) }, 90.0, m)
        for (m in listOf(80.0, 700.0)) {
            val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
            val p = beside(m)
            repeat(6) { e.update(GpsFix(p.lat, p.lon, 0.0, null, 5.0, it * 1000L)) }
            e.setTrack(Track("renamed", t.points), false, emptyList())
            assertTrue(assertNotNull(e.update(GpsFix(p.lat, p.lon, 0.0, null, 5.0, 6_000L)).match).offTrack, "$m m beside the track")
        }
    }

    @Test
    fun `wrong direction is detected at 10 Hz`() {
        val t = buildTrack(0.0 to 3000.0, start = start, step = 20.0)
        val e = NavigationEngine().apply { setTrack(t, false, emptyList()) }
        var s: NavState? = null
        for (i in 0..200) {
            s = e.update(GpsFix(t.poseAt(2500.0 - i * 1.0).lat, t.poseAt(2500.0 - i * 1.0).lon, 10.0, 180.0, 5.0, i * 100L))
            if (i == 50) assertFalse(s.wrongDirection) // 50 m back – not yet
        }
        assertTrue(s!!.wrongDirection)
    }

    @Test
    fun `heading turns as fast per second at 10 Hz as at 1 Hz`() {
        val once = HeadingFilter().apply { update(0.0, 10.0) }.update(90.0, 10.0, 1.0)!!
        val tenTimes = HeadingFilter().apply { update(0.0, 10.0) }.let { f -> (1..10).map { f.update(90.0, 10.0, 0.1)!! }.last() }
        assertEquals(once, tenTimes, 1e-9)
    }

    @Test
    fun `far from a long track the whole track is searched only about once a second at 10 Hz`() {
        val t = buildTrack(0.0 to 3000.0, start = start)
        val m = TrackMatcher(t)
        val far = destination(start, 270.0, 20_000.0) // beyond the search grid: every segment is checked
        var match: TrackMatch? = null
        for (i in 0 until 100) { // 10 s at 10 Hz, every 10th fix decides
            val p = destination(far, 0.0, i * 1.0)
            match = m.update(p.lat, p.lon, 0.0, 10.0, 0.1, 5.0, decide = i % 10 == 0)
        }
        assertEquals(10, m.globalSearches)
        assertEquals(20_000.0, assertNotNull(match).distanceToTrackM, 50.0)

        // Back on the track somewhere else: found again within a second
        var i = 100
        var found: Int? = null
        while (found == null && i < 130) {
            val on = t.poseAt(2500.0 + (i - 100) * 1.0)
            if (abs(m.update(on.lat, on.lon, 0.0, 10.0, 0.1, 5.0, decide = i % 10 == 0).alongM - (2500.0 + (i - 100))) < 5.0) found = i
            i++
        }
        assertTrue(found != null && found - 100 <= 10, "found again after ${found?.minus(100)} fixes")
    }

    @Test
    fun `without a track the map has turned soon after a bend`() {
        // 30 km/h through a 90° bend of 15 m radius, then straight on
        val speed = 30.0 / 3.6
        val turnS = 15.0 * Math.PI / 2 / speed
        for (stepMs in listOf(1000L, 100L)) {
            val e = NavigationEngine()
            var p = start
            var ms = 0L
            var turnedAfterS: Double? = null
            while (turnedAfterS == null && ms < 20_000L) {
                val s = ms / 1000.0 - 5.0 // the bend starts after 5 s
                val course = (s / turnS).coerceIn(0.0, 1.0) * 90.0
                val shown = assertNotNull(e.update(GpsFix(p.lat, p.lon, speed, course, 5.0, ms)).display.headingDeg)
                if (shown in 81.0..99.0) turnedAfterS = s - turnS
                p = destination(p, course, speed * stepMs / 1000.0)
                ms += stepMs
            }
            assertTrue(assertNotNull(turnedAfterS) <= 1.5, "$stepMs ms between fixes: turned $turnedAfterS s after the bend")
        }
    }
}
