package app.northstar.settings

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import app.northstar.core.obd.CoolantWarning
import app.northstar.core.search.MapPoiCategory
import app.northstar.module.settingsPrefs
import app.northstar.ui.NorthstarAccent
import app.northstar.ui.UiStyle
import kotlin.reflect.KProperty
import androidx.core.content.edit

enum class NightMode { OFF, ON, AUTO }

/** User settings, persisted in SharedPreferences and observable from Compose. Switches default to off, except the riding aids. */
class Settings(context: Context) {
    private val prefs = context.settingsPrefs("ui")

    /** Size of everything on the map (roads, symbols, labels), like DMD2 "Map Scale". Needs a map reload. */
    var mapScale by pref(prefs.getFloat("mapScale", 1.0f).coerceIn(0.5f, 3f)) { putFloat("mapScale", it) }
    /** Text size of map labels on top of [mapScale]. Needs a map reload. */
    var labelScale by pref(prefs.getFloat("labelScale", 1.0f).coerceIn(0.5f, 3f)) { putFloat("labelScale", it) }
    var highContrast by pref(prefs.getBoolean("highContrast", false)) { putBoolean("highContrast", it) }
    var nightMode by pref(NightMode.entries.getOrElse(prefs.getInt("nightMode", if (prefs.getBoolean("night", false)) 1 else 0)) { NightMode.OFF }) { putInt("nightMode", it.ordinal) }
    /** Map theme ([app.northstar.map.MapTheme] name or "file:<zip>" of an imported one); changing it reloads the map. */
    var mapTheme by pref(prefs.getString("mapTheme", null) ?: "OFFROAD") { putString("mapTheme", it) }
    /** Switch "Map POIs" off: no POI symbols of the map itself. Needs a map reload. */
    var hidePois by pref(prefs.getBoolean("hidePois", false)) { putBoolean("hidePois", it) }
    /** Categories of the map's own POIs that are shown while [hidePois] is off. Needs a map reload. */
    var mapPoiCategories by pref(prefs.getStringSet("mapPoiCategories", null)?.let(MapPoiCategory::fromNames) ?: MapPoiCategory.DEFAULT) { set ->
        putStringSet("mapPoiCategories", set.mapTo(mutableSetOf()) { it.name })
    }
    val hiddenMapPois: Set<MapPoiCategory> get() = if (hidePois) MapPoiCategory.entries.toSet() else MapPoiCategory.entries.toSet() - mapPoiCategories
    /** Look of panels, cards and buttons: flat, raised (shadow, light edge) or glass. */
    var uiStyle by pref(UiStyle.entries.getOrElse(prefs.getInt("uiStyle", UiStyle.RAISED.ordinal)) { UiStyle.RAISED }) { putInt("uiStyle", it.ordinal) }

    /** Accent color of the menu and the map cards (saved by name since 0.5.4, "accent" held a number). */
    var accent by pref(NorthstarAccent.saved(prefs.getString("accentName", null), prefs.getInt("accent", 0))) { putString("accentName", it.name) }
    var colorBySurface by pref(prefs.getBoolean("colorBySurface", false)) { putBoolean("colorBySurface", it) }
    // Both at the bottom right of the whole map: one of them at a time, switching one on switches the other off. Both on is
    // from an older version or its settings file: the elevation stays
    init { if (prefs.getBoolean("elevationCard", false) && prefs.getBoolean("overviewMap", false)) prefs.edit { putBoolean("overviewMap", false) } }
    private var overviewOn by pref(prefs.getBoolean("overviewMap", false)) { putBoolean("overviewMap", it) }
    private var elevationOn by pref(prefs.getBoolean("elevationCard", false)) { putBoolean("elevationCard", it) }
    /** Small map of the whole track. */
    var overviewMap: Boolean
        get() = overviewOn
        set(on) { overviewOn = on; if (on) elevationOn = false }
    /** Elevation profile of the track ahead. */
    var elevationCard: Boolean
        get() = elevationOn
        set(on) { elevationOn = on; if (on) overviewOn = false }
    /** Follow mode zooms by speed (closer when slow, wider when fast). Off: the zoom stays where the rider put it. */
    var autoZoom by pref(prefs.getBoolean("autoZoom", false)) { putBoolean("autoZoom", it) }
    /** Map turned in the riding direction (track-up) or north up – the button in the dock, the remote's B. */
    var trackUp by pref(prefs.getBoolean("trackUp", true)) { putBoolean("trackUp", it) }
    /** Landscape (default) / Portrait hold the screen (bike mount vibration); Auto follows the device. */
    var orientation by pref(ScreenOrientation.entries.getOrElse(prefs.getInt("orientation", ScreenOrientation.LANDSCAPE.ordinal)) { ScreenOrientation.LANDSCAPE }) { putInt("orientation", it.ordinal) }
    /** Landscape / Portrait turned by 180° (device mounted the other way round, e.g. buttons or cable on the other side). */
    var orientationFlipped by pref(prefs.getBoolean("orientationFlipped", false)) { putBoolean("orientationFlipped", it) }
    /** Crosshair (map moved by hand): back to the position after this many seconds without operation, 0 = off. */
    var crosshairSeconds by pref(prefs.getInt("crosshairSeconds", 10)) { putInt("crosshairSeconds", it) }
    /** Track-up while standing: turn the map with the device compass (the GPS course needs movement). */
    var compassWhenStanding by pref(prefs.getBoolean("compassWhenStanding", false)) { putBoolean("compassWhenStanding", it) }
    var showSpeed by pref(prefs.getBoolean("showSpeed", false)) { putBoolean("showSpeed", it) }
    /** Clock, battery and GPS altitude at the top (the system status bar is hidden). */
    var showStatusLine by pref(prefs.getBoolean("showStatusLine", false)) { putBoolean("showStatusLine", it) }
    /** GPX tracks on the map: line width factor, one color for all (0 = a color per file) and opacity. */
    var trackWidth by pref(prefs.getFloat("trackWidth", 1.0f)) { putFloat("trackWidth", it) }
    var trackColor by pref(prefs.getInt("trackColor", 0)) { putInt("trackColor", it) }
    var trackOpacity by pref(prefs.getFloat("trackOpacity", 1.0f)) { putFloat("trackOpacity", it) }
    /** GPX waypoints (POIs) on the map: symbol color (a color in a Garmin name like "Flag, Blue" wins) and size factor. */
    var poiColor by pref(prefs.getInt("poiColor", 0xFFFF6D00.toInt())) { putInt("poiColor", it) }
    var poiSize by pref(prefs.getFloat("poiSize", 1.0f)) { putFloat("poiSize", it) }
    /** GPS signal and accuracy in the status bar (bar off: in the dashboard's top row). */
    var showGpsStatus by pref(prefs.getBoolean("showGpsStatus", true)) { putBoolean("showGpsStatus", it) }
    /** Landscape: data tiles in a column next to the map instead of cards on it. */
    var dashboard by pref(prefs.getBoolean("dashboard", true)) { putBoolean("dashboard", it) }
    /** Second dashboard: "Home" toggles to favorite apps and a widget beside the map (screen/AppsDashboard.kt). */
    var appsDashboard by pref(prefs.getBoolean("appsDashboard", true)) { putBoolean("appsDashboard", it) }
    /** What is left of the followed track: card on the dashboard's map, and what it and the card on the full map show. */
    var aheadCard by pref(prefs.getBoolean("aheadCard", true)) { putBoolean("aheadCard", it) }
    var aheadBar by pref(prefs.getBoolean("aheadBar", true)) { putBoolean("aheadBar", it) }
    var aheadSurface by pref(prefs.getBoolean("aheadSurface", true)) { putBoolean("aheadSurface", it) }
    /** The time left on the track instead of the time of day at its end; a tap on either changes it. */
    var timeLeft by pref(prefs.getBoolean("timeLeft", false)) { putBoolean("timeLeft", it) }
    var aheadArrival by pref(prefs.getBoolean("aheadArrival", true)) { putBoolean("aheadArrival", it) }
    /** Folder with elevation data (*.hgt) for hillshading and elevation profiles. Needs a map reload. */
    /** Elevation download: US tiles from USGS 3DEP (bare-earth lidar, ~50 MB per tile) instead of SRTM. */
    var usgsElevation by pref(prefs.getBoolean("usgsElevation", false)) { putBoolean("usgsElevation", it) }
    var demFolder by pref(prefs.getString("demFolder", null)?.let(Uri::parse)) { putString("demFolder", it?.toString()) }

    /** Units of distances, speeds and heights, and of temperatures; by default those of the device ([applyUnits]). The screen is built anew. */
    var distanceUnits by pref(DistanceUnits.entries.getOrElse(prefs.getInt("distanceUnits", 0)) { DistanceUnits.AUTO }) { putInt("distanceUnits", it.ordinal) }
    var temperatureUnits by pref(TemperatureUnits.entries.getOrElse(prefs.getInt("temperatureUnits", 0)) { TemperatureUnits.AUTO }) { putInt("temperatureUnits", it.ordinal) }
    /** 18:05 or 6:05 PM; fuel in liters or US gallons – both by default as the device. */
    var clockFormat by pref(ClockFormat.entries.getOrElse(prefs.getInt("clockFormat", 0)) { ClockFormat.AUTO }) { putInt("clockFormat", it.ordinal) }
    var volumeUnits by pref(VolumeUnits.entries.getOrElse(prefs.getInt("volumeUnits", 0)) { VolumeUnits.AUTO }) { putInt("volumeUnits", it.ordinal) }

    // Riding aids (Settings › Functions) – on by default, each can be switched off
    /** Red map frame when the followed track is left; the red "to track" card then routes back when tapped. */
    var offTrackWarning by pref(prefs.getBoolean("offTrackWarning", true)) { putBoolean("offTrackWarning", it) }
    /** B held on the remote: saves the position into "My POIs". */
    var markWaypoint by pref(prefs.getBoolean("markWaypoint", true)) { putBoolean("markWaypoint", it) }
    /** Warning when the next fuel station on the track is beyond the range. */
    var fuelWarning by pref(prefs.getBoolean("fuelWarning", true)) { putBoolean("fuelWarning", it) }
    /** Direction and distance to the nearest fuel station while no track is followed. */
    var nearestFuel by pref(prefs.getBoolean("nearestFuel", true)) { putBoolean("nearestFuel", it) }
    /** Sunset and daylight left in the status line. */
    var daylight by pref(prefs.getBoolean("daylight", true)) { putBoolean("daylight", it) }

    /** OBD2: highest engine speed on the dashboard's rev bar (its scale; the last fifth is red). */
    var maxRpm by pref(prefs.getInt("maxRpm", DEFAULT_MAX_RPM)) { putInt("maxRpm", it) }
    /** Coolant temperature (°C) from which the dashboard shows it red and blinking, 0 = no warning (core CoolantWarning). */
    var coolantWarnC by pref(prefs.getInt("coolantWarnC", CoolantWarning.DEFAULT_C)) { putInt("coolantWarnC", it) }
    /** OBD2 adapter (classic Bluetooth, ELM327): connect while the app is open. */
    var obdEnabled by pref(prefs.getBoolean("obdEnabled", false)) { putBoolean("obdEnabled", it) }
    /** Engine values and range from the WunderLINQ app on this device (BMW) instead of an OBD2 adapter (obd/WunderLinq.kt). */
    var wunderLinqData by pref(prefs.getBoolean("wunderLinqData", false)) { putBoolean("wunderLinqData", it) }
    /** One source at a time: switching one on switches the other off. */
    fun useObd(on: Boolean) { if (on) wunderLinqData = false; obdEnabled = on }
    fun useWunderLinq(on: Boolean) { if (on) obdEnabled = false; wunderLinqData = on }
    /** Any source of engine values is switched on. */
    val engineData: Boolean get() = obdEnabled || wunderLinqData
    /** MAC address and name of the adapter found or chosen (null = search the paired devices). */
    var obdMac by pref(prefs.getString("obdMac", null)) { putString("obdMac", it) }
    var obdName by pref(prefs.getString("obdName", null)) { putString("obdName", it) }

    // Last middle of the map (restored at start until the first GPS fix) – not where the rider was: that is LastPosition
    fun saveLastPosition(lat: Double, lon: Double, zoom: Int) {
        prefs.edit { putFloat("lastLat", lat.toFloat()).putFloat("lastLon", lon.toFloat()).putInt("lastZoom", zoom) }
    }

    fun lastPosition(): Triple<Double, Double, Int>? =
        if (!prefs.contains("lastLat")) null
        else Triple(prefs.getFloat("lastLat", 0f).toDouble(), prefs.getFloat("lastLon", 0f).toDouble(), prefs.getInt("lastZoom", 13))

    /** Compose-observable property that writes through to SharedPreferences. */
    private class Pref<T>(private val state: MutableState<T>, private val prefs: SharedPreferences, private val save: SharedPreferences.Editor.(T) -> Unit) {
        operator fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value
        operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            prefs.edit { save(value) }
        }
    }

    companion object {
        const val DEFAULT_MAX_RPM = 10_000
        val MAX_RPM_RANGE = 3_000..20_000
        const val MAX_RPM_STEP = 500
    }

    private fun <T> pref(initial: T, save: SharedPreferences.Editor.(T) -> Unit) = Pref(mutableStateOf(initial), prefs, save)
}
