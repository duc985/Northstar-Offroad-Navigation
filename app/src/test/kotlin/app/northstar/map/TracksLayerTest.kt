package app.northstar.map

import app.northstar.core.nav.Obstacle
import app.northstar.core.nav.ObstacleKind
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.model.DisplayModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class TracksLayerTest {
    @Test
    fun `waypoint names lose phone numbers and underscores`() {
        assertEquals("CAMPING Mirjam", TracksLayer.cleanName("CAMPING_Mirjam +386 40 262 040."))
        assertEquals("Fuel (24h)", TracksLayer.cleanName("Fuel (24h)"))
        assertEquals("", TracksLayer.cleanName(null))
        assertEquals(28, TracksLayer.cleanName("x".repeat(40)).length)
    }

    @Test
    fun `track colors are stable per file and track and differ for neighbours`() {
        assertEquals(TracksLayer.colorFor(1, 0), TracksLayer.colorFor(1, 0))
        assertNotEquals(TracksLayer.colorFor(0, 0), TracksLayer.colorFor(0, 1))
        assertNotEquals(TracksLayer.colorFor(0, 0), TracksLayer.colorFor(1, 0))
        assertEquals(TracksLayer.COLORS[0], TracksLayer.colorFor(0, 0))
    }

    @Test
    fun `a track's own color comes before the color for all tracks and the automatic one`() {
        val track = app.northstar.testing.straightTrack()
        assertEquals(3, TracksLayer.Item("a#0", track, 1, ownColor = 3).shownColor(2))
        assertEquals(2, TracksLayer.Item("a#0", track, 1).shownColor(2))
        assertEquals(1, TracksLayer.Item("a#0", track, 1).shownColor(null))
        // Followed it turns blue, unless the rider chose a color
        assertEquals(TracksLayer.FOLLOWED, TracksLayer.Item("a#0", track, 1).followedColor(null))
        assertEquals(2, TracksLayer.Item("a#0", track, 1).followedColor(2))
        assertEquals(3, TracksLayer.Item("a#0", track, 1, ownColor = 3).followedColor(2))
    }

    @Test
    fun `a new color shows at once and keeps the prepared track`() {
        val track = app.northstar.testing.straightTrack()
        val old = TracksLayer.prepare(emptyList(), listOf(TracksLayer.Item("a#0", track, 1)))
        val new = TracksLayer.prepare(old, listOf(TracksLayer.Item("a#0", track, 1, reversed = true, ownColor = 3)))
        assertEquals(3, new.single().item.shownColor(null))
        assertEquals(true, new.single().item.reversed)
        assertSame(old.single(), new.single(), "the followed track stays the same: surface colors and obstacles are kept")

        val auto = TracksLayer.prepare(new, listOf(TracksLayer.Item("a#0", track, 1)))
        assertEquals(1, auto.single().item.shownColor(null), "back to automatic")

        val reloaded = app.northstar.testing.straightTrack()
        assertNotSame(old.single(), TracksLayer.prepare(auto, listOf(TracksLayer.Item("a#0", reloaded, 1))).single(), "changed file")
    }

    @Test
    fun `reversing the followed track keeps its obstacles, another track drops them`() {
        val a = TracksLayer.Item("a#0", app.northstar.testing.straightTrack(), 1)
        val b = TracksLayer.Item("b#0", app.northstar.testing.straightTrack(), 2)
        val layer = TracksLayer(1f)
        layer.setTracks(listOf(a, b), "a#0", reversed = false, waypoints = emptyList())
        layer.setObstacles(listOf(Obstacle(ObstacleKind.GATE, 46.0, 14.0, "Gate")))

        layer.setTracks(listOf(a, b), "a#0", reversed = true, waypoints = emptyList())
        assertEquals(1, layer.obstacleCount)

        layer.setTracks(listOf(a, b), "b#0", reversed = true, waypoints = emptyList())
        assertEquals(0, layer.obstacleCount)
    }

    @Test
    fun `what is ridden stays gray when a waypoint is saved or a color chosen, not on another way`() {
        val a = TracksLayer.Item("a#0", app.northstar.testing.straightTrack(), 1)
        val b = TracksLayer.Item("b#0", app.northstar.testing.straightTrack(), 2)
        val layer = TracksLayer(1f)
        layer.setTracks(listOf(a, b), "a#0", reversed = false, waypoints = emptyList())
        layer.setProgress(400.0)

        layer.setTracks(listOf(TracksLayer.Item("a#0", a.track, 1, ownColor = 5), b), "a#0", reversed = false, waypoints = emptyList())
        assertEquals(400.0, layer.activeAlong)

        layer.setTracks(listOf(a, b), "a#0", reversed = true, waypoints = emptyList())
        assertEquals(null, layer.activeAlong)

        layer.setProgress(400.0)
        layer.setTracks(listOf(a, b), "b#0", reversed = true, waypoints = emptyList())
        assertEquals(null, layer.activeAlong)
    }

    @Test
    fun `the color of the GPX file replaces the automatic one, not a chosen one`() {
        val plain = app.northstar.testing.straightTrack()
        val red = app.northstar.core.gpx.Track("Challenge", plain.points, color = 9)
        assertEquals(TracksLayer.colorFor(1, 0), TracksLayer.autoColor(plain, 1, 0))
        val auto = TracksLayer.autoColor(red, 1, 0)
        assertEquals(9, TracksLayer.Item("a#0", red, auto).shownColor(null), "Settings on Auto")
        assertEquals(2, TracksLayer.Item("a#0", red, auto).shownColor(2), "one color for all tracks")
        assertEquals(3, TracksLayer.Item("a#0", red, auto, ownColor = 3).shownColor(2))
    }

    @Test
    fun `a tap on an obstacle opens it before the track, but not where it isn't drawn`() {
        val layer = TracksLayer(1f)
        layer.setDisplayModel(DisplayModel())
        layer.setTracks(listOf(TracksLayer.Item("a#0", app.northstar.testing.straightTrack(), 1)), "a#0", reversed = false, waypoints = emptyList())
        val gate = Obstacle(ObstacleKind.GATE, 46.0, 14.0, "Gate")
        layer.setObstacles(listOf(gate))
        val tapped = mutableListOf<Any>()
        layer.onObstacleTap = { tapped += it }
        layer.onTrackTap = { tapped += "track" }
        layer.onMapTap = { tapped += "map" }

        layer.lastZoom = 15
        layer.onTap(LatLong(46.0, 14.0), null, null)
        assertEquals(listOf<Any>(gate), tapped.toList())

        tapped.clear(); layer.onTap(LatLong(46.05, 14.05), null, null)
        assertEquals(false, gate in tapped, "too far away")

        tapped.clear(); layer.lastZoom = 12
        layer.onTap(LatLong(46.0, 14.0), null, null)
        assertEquals(false, gate in tapped, "no obstacles on the map at this zoom")
    }
}
