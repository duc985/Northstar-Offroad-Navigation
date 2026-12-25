package app.northstar.core.gpx

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GpxColorsTest {
    private val pts = """<trkseg><trkpt lat="40.0" lon="-30.0"/><trkpt lat="40.01" lon="-30.0"/></trkseg>"""
    private fun garmin(color: String, prefix: String = "gpxx") =
        "<extensions><$prefix:TrackExtension><$prefix:DisplayColor>$color</$prefix:DisplayColor></$prefix:TrackExtension></extensions>"

    /** Like a file from Garmin BaseCamp: two prefixes for the same namespace, waypoints with extensions of their own. */
    private fun file(body: String) = """<?xml version="1.0" encoding="utf-8"?>
<gpx creator="Garmin Desktop App" version="1.1" xmlns="http://www.topografix.com/GPX/1/1"
 xmlns:gpxx="http://www.garmin.com/xmlschemas/GpxExtensions/v3" xmlns:gpxtrx="http://www.garmin.com/xmlschemas/GpxExtensions/v3"
 xmlns:gpx_style="http://www.topografix.com/GPX/gpx_style/0/2">
<wpt lat="40.0" lon="-30.0"><name>Start</name><extensions><gpxx:WaypointExtension><gpxx:DisplayMode>SymbolAndName</gpxx:DisplayMode></gpxx:WaypointExtension></extensions></wpt>
$body</gpx>"""

    private fun colors(body: String) = GpxParser.parse(file(body).byteInputStream(), "t").tracks.map { it.color }

    @Test
    fun `every track gets the color its file gives it`() {
        assertEquals(
            listOf(GpxColors.garmin("Green"), GpxColors.garmin("Red"), GpxColors.garmin("Yellow"), null),
            colors(
                "<trk><name>Day 1</name>${garmin("Green")}$pts</trk><trk><name>Challenge</name>${garmin("Red", "gpxtrx")}$pts</trk>" +
                    "<trk><name>Alternative</name>$pts${garmin(" Yellow ")}</trk><trk><name>None</name>$pts</trk>",
            ),
        )
    }

    @Test
    fun `routes, the style extension and tracks split at a gap`() {
        val rte = """<rte><extensions><gpxx:RouteExtension><gpxx:DisplayColor>Blue</gpxx:DisplayColor></gpxx:RouteExtension></extensions><rtept lat="40.0" lon="-30.0"/><rtept lat="40.01" lon="-30.0"/></rte>"""
        val style = "<trk><extensions><gpx_style:line><gpx_style:color>12ab34</gpx_style:color></gpx_style:line></extensions>$pts</trk>"
        val split = """<trk>${garmin("Red")}$pts<trkseg><trkpt lat="41.0" lon="-30.0"/><trkpt lat="41.01" lon="-30.0"/></trkseg></trk>"""
        val red = GpxColors.garmin("Red")
        assertEquals(listOf(GpxColors.garmin("Blue"), 0xFF12AB34.toInt(), red, red), colors(rte + style + split))
    }

    @Test
    fun `a color of points or somewhere else is not the track's`() {
        val inPoint = """<trk><trkseg><trkpt lat="40.0" lon="-30.0">${garmin("Red")}</trkpt><trkpt lat="40.01" lon="-30.0"/></trkseg></trk>"""
        val loose = "<trk><extensions><color>ff0000</color><gpxx:DisplayColor>Red</gpxx:DisplayColor></extensions>$pts</trk>"
        assertEquals(listOf(null, null), colors(inPoint + loose))
    }

    @Test
    fun `all names of the Garmin schema are known, only those that can't be seen give no color`() {
        val visible = "Black DarkRed DarkGreen DarkYellow DarkBlue DarkMagenta DarkCyan LightGray DarkGray Red Green Yellow Blue Magenta Cyan".split(" ")
        val colors = visible.map { assertNotNull(GpxColors.garmin(it), it) }
        assertEquals(visible.size, colors.toSet().size, "all different")
        assertEquals(setOf(0xFF), colors.map { it ushr 24 }.toSet(), "opaque")
        for (none in listOf("White", "Transparent", "Pink", "")) assertNull(GpxColors.garmin(none), none)
    }

    @Test
    fun `hex colors, nearly white and broken ones give none`() {
        assertEquals(0xFFFF0000.toInt(), GpxColors.hex("#FF0000"))
        assertEquals(0xFF000000.toInt(), GpxColors.hex(" 000000 "))
        for (none in listOf("ffffff", "F5F5F5", "fff", "12345g", "-12345", "")) assertNull(GpxColors.hex(none), none)
    }

    @Test
    fun `renaming the file keeps the color`() {
        val out = GpxRename.rename(file("<trk><name>Old</name>${garmin("Red")}$pts</trk>"), "New")
        val t = GpxParser.parse(out.byteInputStream(), "t").tracks.single()
        assertEquals("New", t.name)
        assertEquals(GpxColors.garmin("Red"), t.color)
    }
}
