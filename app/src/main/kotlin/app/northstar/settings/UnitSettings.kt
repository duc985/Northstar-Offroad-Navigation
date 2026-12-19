package app.northstar.settings

import android.content.Context
import android.text.format.DateFormat
import androidx.core.text.util.LocalePreferences
import app.northstar.core.UnitFormat
import app.northstar.core.Units
import java.util.Locale

/** Distances, speeds and heights: as the device (its region), km or miles. */
enum class DistanceUnits { AUTO, KM, MILES }

/** Temperatures: as the device (its regional preferences), °C or °F. */
enum class TemperatureUnits { AUTO, CELSIUS, FAHRENHEIT }

/** Time of day: as the device (its 24-hour setting), 18:05 or 6:05 PM. */
enum class ClockFormat { AUTO, H24, H12 }

/** Fuel (tank, consumption): as the device (its region), liters or US gallons. */
enum class VolumeUnits { AUTO, LITERS, GALLONS }

/** The units of the device, for "Automatic". */
object DeviceUnits {
    private fun locale() = Locale.getDefault(Locale.Category.FORMAT)

    fun miles(locale: Locale = locale()): Boolean =
        UnitFormat.usesMiles(locale.getUnicodeLocaleType("ms"), locale.country)

    /** Android's temperature preference (Settings › System › Regional preferences, Android 14+), else what the region uses. */
    fun fahrenheit(): Boolean = LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT

    /** Android's "Use 24-hour format" (Settings › System › Date & time), else what the region uses. */
    fun clock12(context: Context): Boolean = !DateFormat.is24HourFormat(context)

    fun gallons(locale: Locale = locale()): Boolean =
        UnitFormat.usesGallons(locale.getUnicodeLocaleType("ms"), locale.country)
}

/** Makes the chosen units the ones everything is shown in (app start, activity start – also after a change of region). */
fun Settings.applyUnits(context: Context) {
    Units.current = UnitFormat(
        miles = when (distanceUnits) { DistanceUnits.AUTO -> DeviceUnits.miles(); DistanceUnits.KM -> false; DistanceUnits.MILES -> true },
        fahrenheit = when (temperatureUnits) { TemperatureUnits.AUTO -> DeviceUnits.fahrenheit(); TemperatureUnits.CELSIUS -> false; TemperatureUnits.FAHRENHEIT -> true },
        clock12 = when (clockFormat) { ClockFormat.AUTO -> DeviceUnits.clock12(context); ClockFormat.H24 -> false; ClockFormat.H12 -> true },
        gallons = when (volumeUnits) { VolumeUnits.AUTO -> DeviceUnits.gallons(); VolumeUnits.LITERS -> false; VolumeUnits.GALLONS -> true },
    )
}
