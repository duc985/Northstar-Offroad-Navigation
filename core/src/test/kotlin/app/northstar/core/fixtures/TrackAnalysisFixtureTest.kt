package app.northstar.core.fixtures

import app.northstar.core.nav.ElevationProfile
import app.northstar.core.nav.ObstacleKind
import app.northstar.core.nav.SurfaceClass
import app.northstar.core.nav.TrackSurface
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Track analysis (length, climb, surface, obstacles) from file to figures. */
class TrackAnalysisFixtureTest {
    private val track = Fixtures.loop()
    private val surface = TrackSurface(track, Fixtures.mapWays(), Fixtures.mapNodes())

    @Test
    fun `the file is read as one track with its waypoint`() {
        val f = Fixtures.loopFile()
        assertEquals("Fixture loop", f.name)
        assertEquals(261, f.tracks.single().points.size)
        assertEquals("Gas Station", f.waypoints.single().sym)
        assertEquals(6500.0, track.lengthMeters, 15.0)
    }

    @Test
    fun `climb and descent`() {
        val e = assertNotNull(ElevationProfile.fromGpx(track))
        // The smoothing and the last meters below the hysteresis are not counted
        val slack = 2 * ElevationProfile.HYSTERESIS_M
        val all = e.climbAhead(0.0, false)
        assertEquals(80.0, all.upM, slack)
        assertEquals(60.0, all.downM, slack)
        val back = e.climbAhead(track.lengthMeters, true)
        assertEquals(60.0, back.upM, slack)
    }

    @Test
    fun `surface in the order it is ridden`() {
        // One step at a right-angled corner is unknown: there the direction fits neither of the two ways
        val runs = surface.runs.filter { it.surface != SurfaceClass.UNKNOWN || it.endM - it.startM > 1.5 * TrackSurface.STEP_M }
        assertEquals(
            listOf(SurfaceClass.PAVED, SurfaceClass.GRAVEL, SurfaceClass.UNPAVED, SurfaceClass.TRAIL, SurfaceClass.UNKNOWN),
            runs.map { it.surface }, "${surface.runs}",
        )
        for ((run, end) in runs.zip(listOf(2000.0, 3500.0, 4700.0, 5500.0, 6500.0)))
            assertTrue(abs(run.endM - end) <= 1.5 * TrackSurface.STEP_M, "$run should end near $end")
        assertEquals(track.lengthMeters / 1000, surface.summaryKm.values.sum(), 0.001)
    }

    @Test
    fun `gate and ford on the way, the bollard of the side path not`() {
        val found = surface.obstacles.onTrack
        assertEquals(listOf(ObstacleKind.GATE, ObstacleKind.FORD), found.map { it.item.kind })
        assertEquals(2700.0, found[0].alongM, 15.0)
        assertEquals(4100.0, found[1].alongM, 15.0)
    }
}
