package app.northstar.ui

import androidx.compose.runtime.Composable
import app.northstar.settings.Settings

/**
 * Switches of the built-in riding aids at the top of Settings › Functions (the modules follow below them).
 * They are part of the core, not modules: each is one setting in [Settings].
 */
@Composable
internal fun RidingAidsCard(s: Settings) {
    SectionTitle("Riding aids")
    Card {
        ToggleRow("Off-track warning", "Red frame around the map when you leave the track; a tap on the red “to track” card routes back to its nearest point", s.offTrackWarning) { s.offTrackWarning = it }
        Divider()
        ToggleRow("Quick waypoint", "Hold B on the remote: saves your position with the time into “My POIs” (and the sync folder)", s.markWaypoint) { s.markWaypoint = it }
        Divider()
        ToggleRow("Next fuel warning", "Warns when the next fuel station on the track is beyond your range", s.fuelWarning) { s.fuelWarning = it }
        Divider()
        ToggleRow("Nearest fuel station", "Direction and distance to the nearest fuel station while no track is followed; tap it to navigate there", s.nearestFuel) { s.nearestFuel = it }
        Divider()
        ToggleRow("Daylight", "Sunset and daylight left in the status line (calculated offline)", s.daylight) { s.daylight = it }
    }
    SectionTitle("Modules")
}
