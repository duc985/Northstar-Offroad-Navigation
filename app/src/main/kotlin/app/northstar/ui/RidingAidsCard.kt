package app.northstar.ui

import androidx.compose.runtime.Composable
import app.northstar.settings.Settings

/** The switches of [RidingAidsCard], for the count on the "Functions" tile. */
internal fun ridingAids(s: Settings): List<Boolean> = listOf(s.offTrackWarning, s.markWaypoint, s.fuelWarning, s.nearestFuel, s.daylight)

/** What is on behind the "Functions" tile: riding aids and modules are counted apart, as the page lists them. */
internal fun functionsSummary(aids: List<Boolean>, modulesOn: Int, modules: Int): String {
    fun count(on: Int, all: Int) = if (on == 0) "all off" else "$on of $all on"
    return "Riding aids: ${count(aids.count { it }, aids.size)} · Modules: ${count(modulesOn, modules)}"
}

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
        ToggleRow("Fuel on track warning", "A yellow card when your range only just reaches the next station on the track, a red one when it does not", s.fuelWarning) { s.fuelWarning = it }
        Divider()
        ToggleRow("Fuel nearby", "Direction and straight distance to the nearest fuel station; with a track in place of the next one on it, if it is clearly nearer. Tap it to navigate there", s.nearestFuel) { s.nearestFuel = it }
        Divider()
        ToggleRow("Daylight", "Sunset and daylight left in the status line (calculated offline)", s.daylight) { s.daylight = it }
    }
    SectionTitle("Modules")
}
