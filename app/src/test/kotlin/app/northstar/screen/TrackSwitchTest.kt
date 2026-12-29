package app.northstar.screen

import app.northstar.core.gpx.Track
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.NavState
import app.northstar.core.nav.NavigationEngine
import app.northstar.core.nav.SurfaceClass
import app.northstar.core.nav.SurfaceProgress
import app.northstar.core.nav.SurfaceRun
import app.northstar.core.nav.poseAt
import app.northstar.testing.straightTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The route back has reached the track: until the next position nothing measured on the route may be shown for the track. */
class TrackSwitchTest {
    /** 900 m to the place on the track from where only 100 m are left. */
    private val tour = straightTrack(n = 21, name = "Tour")
    private val route = Track("Route", tour.points.subList(10, 20))
    private val progress = SurfaceProgress(listOf(SurfaceRun(0.0, tour.lengthMeters, SurfaceClass.PAVED)))
    private var clock = 0L

    private val engine = NavigationEngine()
    /** The newest state, as the screen has it. */
    private var state: NavState? = null

    private fun ride(track: Track, alongM: Double) {
        val p = track.poseAt(alongM)
        clock += 1000
        state = engine.update(GpsFix(p.lat, p.lon, 10.0, 0.0, 4.0, 1_800_000_000_000L + clock, receivedAtMs = clock))
    }
    private fun left(nav: NavState?) = trackAhead(nav, progress)?.left?.totalM

    @Test
    fun `no distance of the route on the track`() {
        engine.setTrack(route, false, emptyList())
        for (m in 0..890 step 10) ride(route, m.toDouble())
        val onRoute = assertNotNull(state)
        assertSame(onRoute, onRoute.on(route, false))

        engine.setTrack(NavigationEngine.prepareTrack(tour, false, emptyList(), resumeAtM = 1_900.0))
        val stale = state
        // The fault: 890 m along the route, taken for 890 m along the track
        assertEquals(tour.lengthMeters - 890, left(stale)!!, 15.0)
        val shown = assertNotNull(stale?.on(tour, false))
        assertNull(left(shown))
        assertEquals(stale!!.fix, shown.fix); assertEquals(stale.display, shown.display)

        ride(tour, 1_900.0)
        assertEquals(tour.lengthMeters - 1_900, left(state?.on(tour, false))!!, 15.0)
    }

    @Test
    fun `the other direction and no track any more`() {
        engine.setTrack(tour, false, emptyList())
        for (m in 0..200 step 10) ride(tour, m.toDouble())
        val s = state!!
        assertNotNull(s.match)
        assertNull(s.on(tour, true).match)
        assertNull(s.on(null, false).match)
        assertSame(s, s.on(straightTrack(n = 21, name = "Tour"), false), "the same file read again, e.g. after a waypoint was saved")
        engine.setTrack(null, false, emptyList()); ride(tour, 210.0)
        val none = state!!
        assertSame(none, none.on(null, true), "without a track there is no direction")
    }
}
