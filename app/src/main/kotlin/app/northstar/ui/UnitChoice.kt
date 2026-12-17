package app.northstar.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.northstar.settings.DeviceUnits
import app.northstar.settings.DistanceUnits
import app.northstar.settings.Settings
import app.northstar.settings.TemperatureUnits

/** Settings › Units: kilometers or miles, °C or °F – "Automatic" takes what the device uses. */
@Composable
internal fun UnitChoice(s: Settings, onReload: () -> Unit) {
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
        Spacer(Modifier.size(6.dp))
    }
}
