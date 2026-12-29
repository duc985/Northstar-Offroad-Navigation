package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.angleDiff
import app.northstar.core.destination
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The map stays still while the rider stands: position and, above all, direction. */
class StandstillTest {
    private val bend = buildTrack(0.0 to 300.0, 90.0 to 300.0, step = 10.0)

    /** Rides [bend] up to [stopM] and stands there with GPS wandering [wanderM]; returns the headings shown while standing. */
    private fun headingsAtStop(e: NavigationEngine, stopM: Double, wanderM: Double, speed: (Int) -> Double = { 0.3 }): List<Double> {
        var t = 0L
        var m = 0.0
        while (m < stopM) { val p = bend.poseAt(m); e.update(GpsFix(p.lat, p.lon, 8.0, if (m < 300) 0.0 else 90.0, 5.0, t)); t += 1000; m += 8 }
        val at = bend.poseAt(stopM).let { GeoPoint(it.lat, it.lon) }
        return (0 until 60).map { k ->
            val p = destination(at, (k * 137.0) % 360, wanderM)
            e.update(GpsFix(p.lat, p.lon, speed(k), (k * 77.0) % 360, 5.0, t + k * 1000L)).display.headingDeg!!
        }
    }

    private fun swing(h: List<Double>) = h.maxOf { abs(angleDiff(h.first(), it)) }

    @Test fun `standing beside a bend of the followed track the map keeps its direction`() {
        for (stop in listOf(270.0, 285.0, 300.0, 310.0)) for (wander in listOf(3.0, 7.0, 12.0)) {
            val e = NavigationEngine().apply { setTrack(bend, false, emptyList()) }
            assertEquals(0.0, swing(headingsAtStop(e, stop, wander)), 1e-9, "stop at $stop, GPS ±$wander m")
        }
    }

    @Test fun `without a track the last course stays`() {
        assertEquals(0.0, swing(headingsAtStop(NavigationEngine(), 270.0, 7.0)), 1e-9)
    }

    @Test fun `a single noisy speed is no start`() {
        val e = NavigationEngine().apply { setTrack(bend, false, emptyList()) }
        assertEquals(0.0, swing(headingsAtStop(e, 285.0, 7.0) { if (it % 7 == 3) 1.6 else 0.2 }), 1e-9)
    }

    @Test fun `riding off turns the map again`() {
        val s = Standstill()
        val a = DisplayPose(46.0, 14.0, 10.0)
        assertEquals(a, s.hold(a, 0.0, 5.0, 0))
        assertEquals(10.0, s.hold(a.copy(headingDeg = 90.0), 0.5, 5.0, 1000)!!.headingDeg)
        assertEquals(null, s.hold(a.copy(headingDeg = 90.0), 2.5, 5.0, 2000)) // riding at once
        assertEquals(90.0, s.hold(a.copy(headingDeg = 90.0), 0.0, 5.0, 3000)!!.headingDeg) // the next stop: its own direction
        // Walking pace: after two seconds
        assertEquals(90.0, s.hold(a, 1.5, 5.0, 4000)!!.headingDeg)
        assertEquals(90.0, s.hold(a, 1.5, 5.0, 5000)!!.headingDeg)
        assertEquals(null, s.hold(a, 1.5, 5.0, 6000))
    }

    @Test fun `pushed along slowly the map turns after a real distance`() {
        val s = Standstill()
        val from = GeoPoint(46.0, 14.0)
        s.hold(DisplayPose(from.lat, from.lon, 0.0), 0.5, 5.0, 0)
        val near = destination(from, 90.0, 20.0); val far = destination(from, 90.0, 27.0)
        assertEquals(0.0, s.hold(DisplayPose(near.lat, near.lon, 90.0), 0.5, 5.0, 40_000)!!.headingDeg)
        assertEquals(90.0, s.hold(DisplayPose(far.lat, far.lon, 90.0), 0.5, 5.0, 54_000)!!.headingDeg)
    }

    @Test fun `reversing the track while standing turns the map, ending it does not`() {
        val e = NavigationEngine().apply { setTrack(bend, false, emptyList()) }
        val before = headingsAtStop(e, 200.0, 3.0).last()
        val p = bend.poseAt(200.0)
        fun fix(t: Long) = e.update(GpsFix(p.lat, p.lon, 0.2, null, 5.0, t)).display.headingDeg!!
        e.setTrack(bend, true, emptyList())
        val turned = fix(200_000)
        assertTrue(abs(angleDiff(before, turned)) > 170)
        e.setTrack(null, false, emptyList())
        assertEquals(turned, fix(201_000), 1e-9)
    }
}
