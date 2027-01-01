package app.northstar.settings

import app.northstar.core.UnitFormat
import app.northstar.core.Units
import app.northstar.core.search.MapPoiCategory
import app.northstar.testing.FakeContext
import app.northstar.ui.NorthstarAccent
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class SettingsTest {
    @TempDir lateinit var tmp: File

    @Test
    fun `all switches are off by default`() {
        val s = Settings(FakeContext(tmp))
        for (on in listOf(s.highContrast, s.hidePois, s.colorBySurface, s.overviewMap, s.autoZoom, s.compassWhenStanding, s.showSpeed, s.showStatusLine, s.elevationCard, s.timeLeft)) assertFalse(on)
        for (on in listOf(s.aheadCard, s.aheadBar, s.aheadSurface, s.aheadArrival)) assertEquals(true, on, "what is left of the track is shown")
        assertEquals(10, s.crosshairSeconds); assertEquals(105, s.coolantWarnC)
        assertEquals(MapPoiCategory.DEFAULT, s.mapPoiCategories)
        assertEquals(MapPoiCategory.entries.toSet() - MapPoiCategory.DEFAULT, s.hiddenMapPois)
        assertEquals(NightMode.OFF, s.nightMode)
        assertEquals(NorthstarAccent.ICE, s.accent)
        assertEquals(1.0f, s.mapScale); assertEquals(1.0f, s.labelScale)
        assertEquals(DistanceUnits.AUTO, s.distanceUnits); assertEquals(TemperatureUnits.AUTO, s.temperatureUnits)
        assertEquals(ClockFormat.AUTO, s.clockFormat); assertEquals(VolumeUnits.AUTO, s.volumeUnits)
        assertNull(s.demFolder); assertNull(s.lastPosition())
    }

    @Test
    fun `changes are kept for the next start`() {
        val ctx = FakeContext(tmp)
        Settings(ctx).apply {
            autoZoom = true; timeLeft = true; trackUp = false; crosshairSeconds = 0; coolantWarnC = 115; mapPoiCategories = setOf(MapPoiCategory.PARKING); nightMode = NightMode.AUTO; accent = NorthstarAccent.entries.last(); mapScale = 1.4f
            saveLastPosition(46.5, 14.2, 12)
        }
        val s = Settings(ctx)
        assertEquals(true, s.autoZoom); assertEquals(true, s.timeLeft); assertFalse(s.trackUp); assertEquals(NightMode.AUTO, s.nightMode); assertEquals(NorthstarAccent.entries.last(), s.accent)
        assertEquals(1.4f, s.mapScale)
        assertEquals(0, s.crosshairSeconds); assertEquals(115, s.coolantWarnC); assertEquals(setOf(MapPoiCategory.PARKING), s.mapPoiCategories)
        s.hidePois = true
        assertEquals(MapPoiCategory.entries.toSet(), s.hiddenMapPois)
        val (lat, lon, z) = s.lastPosition()!!
        assertEquals(46.5, lat, 1e-5); assertEquals(14.2, lon, 1e-5); assertEquals(12, z)
    }

    @Test
    fun `elevation and overview share their place on the map`() {
        val ctx = FakeContext(tmp)
        val s = Settings(ctx)
        s.overviewMap = true; s.elevationCard = true
        assertEquals(true to false, s.elevationCard to s.overviewMap)
        s.overviewMap = true
        assertEquals(false to true, s.elevationCard to s.overviewMap)
        assertEquals(false to true, Settings(ctx).let { it.elevationCard to it.overviewMap }, "kept for the next start")
        // Both on, from an older version or its settings file: the elevation stays, and the overview doesn't come back with it off
        ctx.getSharedPreferences("ui", 0).edit().putBoolean("elevationCard", true).putBoolean("overviewMap", true).apply()
        val old = Settings(ctx)
        assertEquals(true to false, old.elevationCard to old.overviewMap)
        old.elevationCard = false
        assertEquals(false to false, Settings(ctx).let { it.elevationCard to it.overviewMap })
    }

    @Test
    fun `chosen units are kept and used`() {
        val ctx = FakeContext(tmp)
        Settings(ctx).apply { distanceUnits = DistanceUnits.MILES; temperatureUnits = TemperatureUnits.FAHRENHEIT; clockFormat = ClockFormat.H12; volumeUnits = VolumeUnits.GALLONS }
        try {
            Settings(ctx).applyUnits(ctx)
            assertEquals(UnitFormat(miles = true, fahrenheit = true, clock12 = true, gallons = true), Units.current)
            Settings(ctx).apply {
                distanceUnits = DistanceUnits.KM; temperatureUnits = TemperatureUnits.CELSIUS; clockFormat = ClockFormat.H24; volumeUnits = VolumeUnits.LITERS
                applyUnits(ctx)
            }
            assertEquals(UnitFormat(), Units.current)
        } finally { Units.current = UnitFormat() }
    }

    @Test
    fun `automatic distances follow the region`() {
        assertEquals(true, DeviceUnits.miles(Locale.US)); assertEquals(true, DeviceUnits.miles(Locale.UK))
        assertFalse(DeviceUnits.miles(Locale.GERMANY)); assertFalse(DeviceUnits.miles(Locale.forLanguageTag("en-US-u-ms-metric")))
        assertEquals(true, DeviceUnits.gallons(Locale.US)); assertFalse(DeviceUnits.gallons(Locale.UK)); assertFalse(DeviceUnits.gallons(Locale.GERMANY))
    }

    @Test
    fun `an unknown night mode from a settings file falls back instead of crashing at every start`() {
        val ctx = FakeContext(tmp)
        ctx.getSharedPreferences("ui", 0).edit().putInt("nightMode", 7).apply()
        assertEquals(NightMode.OFF, Settings(ctx).nightMode)
    }

    @Test
    fun `the old night switch becomes night mode on, an unknown accent falls back`() {
        val ctx = FakeContext(tmp)
        ctx.getSharedPreferences("ui", 0).edit().putBoolean("night", true).putInt("accent", 99).apply()
        val s = Settings(ctx)
        assertEquals(NightMode.ON, s.nightMode)
        assertEquals(NorthstarAccent.ICE, s.accent)
    }
}
