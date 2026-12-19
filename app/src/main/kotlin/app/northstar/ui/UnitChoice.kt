package app.northstar.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.northstar.settings.ClockFormat
import app.northstar.settings.DeviceUnits
import app.northstar.settings.DistanceUnits
import app.northstar.settings.Settings
import app.northstar.settings.TemperatureUnits
import app.northstar.settings.VolumeUnits

/** Settings › Units: kilometers or miles, °C or °F, 24 or 12 hours, liters or gallons – "Automatic" takes what the device uses. */
@Composable
internal fun UnitChoice(s: Settings, onReload: () -> Unit) {
    val context = LocalContext.current
    Card {
        Segments(
            "Distance and speed", DistanceUnits.entries, s.distanceUnits,
            { when (it) { DistanceUnits.AUTO -> "Automatic"; DistanceUnits.KM -> "km"; DistanceUnits.MILES -> "Miles" } },
            note = "Automatic: as this device, ${if (DeviceUnits.miles()) "miles" else "km"} · with miles: mph, altitude in feet",
        ) { s.distanceUnits = it; onReload() }
        Segments(
            "Temperature", TemperatureUnits.entries, s.temperatureUnits,
            { when (it) { TemperatureUnits.AUTO -> "Automatic"; TemperatureUnits.CELSIUS -> "°C"; TemperatureUnits.FAHRENHEIT -> "°F" } },
            note = "Automatic: as this device, ${if (DeviceUnits.fahrenheit()) "°F" else "°C"}",
        ) { s.temperatureUnits = it; onReload() }
        Segments(
            "Time", ClockFormat.entries, s.clockFormat,
            { when (it) { ClockFormat.AUTO -> "Automatic"; ClockFormat.H24 -> "18:00"; ClockFormat.H12 -> "6:00 PM" } },
            note = "Automatic: as this device, ${if (DeviceUnits.clock12(context)) "6:00 PM" else "18:00"}",
        ) { s.clockFormat = it; onReload() }
        Segments(
            "Fuel", VolumeUnits.entries, s.volumeUnits,
            { when (it) { VolumeUnits.AUTO -> "Automatic"; VolumeUnits.LITERS -> "Liters"; VolumeUnits.GALLONS -> "Gallons" } },
            note = "Automatic: as this device, ${if (DeviceUnits.gallons()) "gallons" else "liters"} · gallons are US gallons, consumption in mpg",
        ) { s.volumeUnits = it; onReload() }
        Spacer(Modifier.size(6.dp))
    }
}
