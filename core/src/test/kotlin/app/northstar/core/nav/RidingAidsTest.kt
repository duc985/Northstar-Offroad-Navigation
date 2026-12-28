package app.northstar.core.nav

import app.northstar.core.UnitFormat
import app.northstar.core.daylight
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import java.time.ZonedDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RidingAidsTest {

    @Test
    fun `next fuel against range`() {
        assertEquals(FuelLevel.OK, FuelCheck.check(200.0, 40.0, 150.0, true)!!.level)
        assertEquals(FuelLevel.TIGHT, FuelCheck.check(60.0, 40.0, 150.0, true)!!.level)
        val short = FuelCheck.check(100.0, 142.0, 300.0, true)!!
        assertEquals(FuelLevel.SHORT, short.level)
        assertEquals(-42.0, short.marginKm, 1e-9)
    }

    @Test
    fun `no station ahead - the range must reach the track end`() {
        assertEquals(FuelLevel.SHORT, FuelCheck.check(120.0, null, 180.0, true)!!.level)
        assertEquals(FuelLevel.OK, FuelCheck.check(120.0, null, 20.0, true)!!.level)
        // Stations not searched yet: nothing to say
        assertNull(FuelCheck.check(120.0, null, 180.0, false))
        assertNull(FuelCheck.check(120.0, null, null, true))
    }

    @Test
    fun `a fuel level is left only when it is clearly better`() {
        fun at(km: Double) = FuelCheck.check(100.0 + km, 100.0, 300.0, true)!!
        assertEquals(FuelLevel.TIGHT, FuelCheck.steady(at(31.0), FuelLevel.TIGHT).level)
        assertEquals(FuelLevel.OK, FuelCheck.steady(at(31.0), FuelLevel.OK).level)
        assertEquals(FuelLevel.OK, FuelCheck.steady(at(32.1), FuelLevel.TIGHT).level)
        assertEquals(FuelLevel.SHORT, FuelCheck.steady(at(0.5), FuelLevel.SHORT).level)
        assertEquals(FuelLevel.TIGHT, FuelCheck.steady(at(2.5), FuelLevel.SHORT).level)
        assertEquals(FuelLevel.SHORT, FuelCheck.steady(at(-0.1), FuelLevel.TIGHT).level) // worse: at once
        assertEquals(FuelLevel.OK, FuelCheck.steady(at(200.0), FuelLevel.SHORT).level) // filled up
    }

    @Test
    fun `fuel warning says what is spare or short`() {
        val km = UnitFormat(); val mi = UnitFormat(miles = true)
        val bp = Ahead(FuelStation(0.0, 0.0, "BP"), 45_000.0, 1_000.0)
        val tight = FuelNotice.of(FuelCheck.check(62.9, 46.0, 200.0, true), bp)!!
        assertEquals("Fuel on track", tight.title()); assertEquals("16 km spare", tight.margin(km)); assertEquals("10 mi spare", tight.margin(mi))
        assertEquals("BP", tight.station); assertEquals(false, tight.short)
        val short = FuelNotice.of(FuelCheck.check(39.8, 46.0, 200.0, true), bp)!!
        assertEquals("7 km short", short.margin(km)); assertEquals(true, short.short)
        val none = FuelNotice.of(FuelCheck.check(39.8, null, 46.0, true), null)!!
        assertEquals("No fuel on track", none.title()); assertEquals("7 km short at end", none.margin(km))
        // Enough, nothing known, or the last kilometers of a track without a station: no warning
        assertNull(FuelNotice.of(FuelCheck.check(200.0, 46.0, 200.0, true), bp))
        assertNull(FuelNotice.of(null, null))
        assertNull(FuelNotice.of(FuelCheck.check(50.0, null, 46.0, true), null))
    }

    @Test
    fun `time left`() {
        assertEquals("< 1 min", timeLeftText(20.0)); assertEquals("35 min", timeLeftText(2_100.0))
        assertEquals("1 h 00", timeLeftText(3_590.0)); assertEquals("2 h 05", timeLeftText(7_500.0))
        assertEquals("14 h", timeLeftText(14 * 3_600.0 + 600)); assertEquals("–", timeLeftText(Double.NaN))
    }

    private val track = Track("t", listOf(TrackPoint(51.0, 5.0), TrackPoint(51.0, 5.01), TrackPoint(51.01, 5.01)))

    @Test
    fun `join at the start, reversed at the end`() {
        val s = TrackJoin.start(track, false, 51.0, 5.0)!!
        assertEquals(5.0, s.lon, 1e-12); assertEquals(0.0, s.distanceM, 1e-6)
        val r = TrackJoin.start(track, true, null, null)!!
        assertEquals(51.01, r.lat, 1e-12); assertEquals(track.lengthMeters, r.alongM, 1e-9)
    }

    @Test
    fun `nearest point is projected onto the segment`() {
        // 100 m north of the middle of the first (east-west) segment
        val n = TrackJoin.nearest(track, 51.0009, 5.005)!!
        assertEquals(51.0, n.lat, 1e-9)
        assertEquals(5.005, n.lon, 1e-6)
        assertTrue(n.distanceM in 95.0..105.0, "distance ${n.distanceM}")
        assertEquals(track.cumulativeMeters[1] / 2, n.alongM, 2.0)
    }

    @Test
    fun `daylight left before sunset, sunrise after it`() {
        // Vught (NL), 14 Dec 2026: sunset about 15:30 UTC (16:30 local)
        val lat = 51.65; val lon = 5.32
        val noon = ZonedDateTime.of(2026, 12, 14, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val d = daylight(lat, lon, noon)
        assertTrue(!d.dark)
        val left = assertNotNull(d.leftMs)
        assertTrue(left in (3 * 3_600_000L)..(4 * 3_600_000L), "left ${left / 60_000} min")
        val evening = noon + 8 * 3_600_000L
        val e = daylight(lat, lon, evening)
        assertTrue(e.dark); assertNull(e.leftMs)
        val rise = assertNotNull(e.nextSunriseMs)
        assertTrue(rise > evening && rise - evening < 16 * 3_600_000L)
    }
}
