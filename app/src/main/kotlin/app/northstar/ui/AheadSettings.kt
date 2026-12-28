package app.northstar.ui

import androidx.compose.runtime.Composable
import app.northstar.settings.Settings

/** Settings › Tracks: what the cards on the map say about the rest of the followed track ([SurfaceLeft]). */
@Composable
internal fun AheadSettings(s: Settings) {
    SectionTitle("While following: what is left")
    ToggleGrid(
        { m -> ToggleTile(NorthstarIcons.Cockpit, "Card on the dashboard", "On the map, top left", s.aheadCard, m, enabled = s.dashboard) { s.aheadCard = it } },
        { m -> ToggleTile(NorthstarIcons.Route, "Bar", "The whole track by surface, with your position", s.aheadBar, m) { s.aheadBar = it } },
        { m -> ToggleTile(NorthstarIcons.Layers, "Unpaved and paved", "Distance left on each", s.aheadSurface, m) { s.aheadSurface = it } },
        { m -> ToggleTile(NorthstarIcons.Flag, "Arrival", "At your own pace, without breaks. A tap on it shows the time left", s.aheadArrival, m) { s.aheadArrival = it } },
    )
}
