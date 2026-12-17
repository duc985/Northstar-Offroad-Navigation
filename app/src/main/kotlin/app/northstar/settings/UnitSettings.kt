package app.northstar.settings

import androidx.core.text.util.LocalePreferences
import app.northstar.core.UnitFormat
import app.northstar.core.Units
import java.util.Locale

/** Distances, speeds and heights: as the device (its region), km or miles. */
enum class DistanceUnits { AUTO, KM, MILES }

/** Temperatures: as the device (its regional preferences), °C or °F. */
enum class TemperatureUnits { AUTO, CELSIUS, FAHRENHEIT }

/** The units of the device, for "Automatic". */
object DeviceUnits {
    fun miles(locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): Boolean =
        UnitFormat.usesMiles(locale.getUnicodeLocaleType("ms"), locale.country)

    /** Android's temperature preference (Settings › System › Regional preferences, Android 14+), else what the region uses. */
    fun fahrenheit(): Boolean = LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT
}

/** Makes the chosen units the ones everything is shown in (app start, activity start – also after a change of region). */
fun Settings.applyUnits() {
    Units.current = UnitFormat(
        miles = when (distanceUnits) { DistanceUnits.AUTO -> DeviceUnits.miles(); DistanceUnits.KM -> false; DistanceUnits.MILES -> true },
        fahrenheit = when (temperatureUnits) { TemperatureUnits.AUTO -> DeviceUnits.fahrenheit(); TemperatureUnits.CELSIUS -> false; TemperatureUnits.FAHRENHEIT -> true },
    )
}
