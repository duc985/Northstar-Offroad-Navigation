package app.northstar.data

import app.northstar.core.nav.SurfaceClass
import app.northstar.testing.FakeStore
import app.northstar.testing.poi
import app.northstar.testing.straightTrack
import app.northstar.testing.way
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Tile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackDataLoaderTest {
    // 2 km north from (46, 14)
    private val track = straightTrack(n = 21, stepM = 100.0, ele = { 300.0 + it * 5 })
    private val lat1 = track.points.last().lat

    @Test
    fun `fuel stations count once, also as areas, ways keep only the tags needed`() {
        val store = FakeStore(
            BoundingBox(45.9, 13.9, 46.2, 14.1),
            pois = { listOf(poi(46.005, 14.001, "amenity" to "fuel", "name" to "Petrol"), poi(46.01, 14.0, "barrier" to "gate"), poi(46.0, 14.0, "amenity" to "bench")) },
            ways = {
                listOf(
                    way(listOf(46.0 to 14.0, lat1 to 14.0), "highway" to "track", "tracktype" to "grade3", "name" to "dropped"),
                    way(listOf(46.015 to 14.002, 46.015 to 14.003, 46.016 to 14.003), "amenity" to "fuel", "name" to "OMV"),
                    way(listOf(46.0 to 14.0, 46.001 to 14.0), "building" to "yes"),
                )
            },
        )
        val data = TrackDataLoader.load(track, store, null)
        assertEquals(setOf("Petrol", "OMV"), data.fuel.map { it.name }.toSet(), "same station from many tiles once")
        assertEquals(2, data.fuel.size)
        val s = assertNotNull(data.surface)
        assertTrue(s.summaryKm.getOrDefault(SurfaceClass.UNPAVED, 0.0) + s.summaryKm.getOrDefault(SurfaceClass.GRAVEL, 0.0) > 1.5)
        assertEquals(1, s.obstacles.onTrack.size)
        assertNotNull(data.elevation, "from the GPX")
    }

    @Test
    fun `a station mapped only as an area counts as far out as one mapped as a point`() {
        // 4 km east of the track: outside the tiles next to it, inside the fuel radius
        val lon = 14.0 + 4_000 / (111_320 * kotlin.math.cos(Math.toRadians(46.0)))
        val area = way(listOf(46.01 to lon, 46.01 to lon + 0.0004, 46.0104 to lon + 0.0004, 46.0104 to lon), "amenity" to "fuel", "name" to "Area")
        val store = object : FakeStore(BoundingBox(45.9, 13.9, 46.2, 14.2)) {
            // Only in its own tile, as in a real map
            override fun readMapData(tile: Tile) = super.readMapData(tile).also { if (tile.boundingBox.contains(46.0102, lon + 0.0002)) it.ways += area }
        }
        val data = TrackDataLoader.load(track, store, null)
        assertEquals(listOf("Area"), data.fuel.map { it.name })
    }

    @Test
    fun `the surface of a track on the map is read once per set of maps`() {
        val store = FakeStore(BoundingBox(45.9, 13.9, 46.2, 14.1), ways = { listOf(way(listOf(46.0 to 14.0, lat1 to 14.0), "highway" to "track", "tracktype" to "grade2")) })
        val runs = assertNotNull(TrackDataLoader.loadSurface(track, store)).runs
        assertEquals(listOf(SurfaceClass.GRAVEL), runs.map { it.surface })
        assertEquals(TrackDataLoader.load(track, store, null).surface?.runs, runs, "as for the followed track")

        val dir = java.nio.file.Files.createTempDirectory("surface").toFile()
        try {
            SurfaceStore(dir, "maps").save(track, runs)
            assertEquals(runs, SurfaceStore(dir, "maps").load(track))
            assertNull(SurfaceStore(dir, "newer maps").load(track))
            assertNull(SurfaceStore(dir, "maps").load(straightTrack(n = 5)))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `the corridor covers the track and its neighbours, and a cancel stops the reading`() {
        val tiles = TrackDataLoader.tilesAlong(track)
        assertEquals(tiles.size, tiles.toSet().size)
        assertTrue(tiles.size in 9..20, "${tiles.size} tiles for 2 km")
        val store = FakeStore(BoundingBox(45.9, 13.9, 46.2, 14.1))
        var n = 0
        assertFailsWith<IllegalStateException> { TrackDataLoader.load(track, store, null) { if (++n > 3) error("cancelled") } }
        assertEquals(3, store.tilesRead.size)
        val empty = TrackDataLoader.load(straightTrack(), FakeStore(BoundingBox(0.0, 0.0, 1.0, 1.0)), null)
        assertTrue(empty.fuel.isEmpty()); assertNull(empty.elevation)
    }
}
