package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals

/** Every rule of [TrackSurface.classify] once: a changed set or order of the rules shows up here. */
class SurfaceClassifyTest {
    private fun check(expected: SurfaceClass?, vararg ways: String) {
        for (w in ways) {
            val tags = w.split(" ").associate { it.substringBefore('=') to it.substringAfter('=') }
            assertEquals(expected, TrackSurface.classify(tags), w)
        }
    }

    @Test
    fun `the surface tag wins over the kind of road`() {
        check(SurfaceClass.PAVED, "highway=track surface=asphalt", "highway=track tracktype=grade5 surface=concrete", "highway=residential surface=sett")
        check(SurfaceClass.GRAVEL, "highway=primary surface=gravel", "highway=track tracktype=grade1 surface=compacted", "highway=service surface=fine_gravel")
        check(SurfaceClass.UNPAVED, "highway=tertiary surface=dirt", "highway=track tracktype=grade1 surface=mud", "highway=unclassified surface=sand")
    }

    @Test
    fun `a track without surface goes by its grade`() {
        check(SurfaceClass.PAVED, "highway=track tracktype=grade1")
        check(SurfaceClass.GRAVEL, "highway=track tracktype=grade2")
        check(SurfaceClass.UNPAVED, "highway=track tracktype=grade3", "highway=track tracktype=grade4", "highway=track tracktype=grade5", "highway=track tracktype=other", "highway=track")
    }

    @Test
    fun `a path is a trail whatever its surface`() =
        check(SurfaceClass.TRAIL, "highway=path", "highway=path surface=asphalt", "highway=bridleway surface=gravel", "highway=footway surface=dirt", "highway=cycleway surface=paved")

    @Test
    fun `roads without surface are paved, an unknown surface does not change that`() =
        check(SurfaceClass.PAVED, "highway=motorway", "highway=secondary_link", "highway=living_street", "highway=service", "highway=tertiary surface=tartan")

    @Test
    fun `no way to ride on`() = check(null, "waterway=river", "surface=gravel", "highway=construction", "highway=bus_stop", "highway=proposed")
}
