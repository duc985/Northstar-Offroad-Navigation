package app.northstar.ui

import androidx.compose.runtime.Composable
import app.northstar.settings.Settings

/** Settings › Tracks: what the cards on the map say about the rest of the followed track ([SurfaceLeft]). */
@Composable
internal fun AheadSettings(s: Settings) {
    SectionTitle("While following: what is left")
    ToggleGrid(
        { m -> ToggleTile(NorthstarIcons.Cockpit, "Card on the dashboard", "On the map, with the buttons Save this place and End", s.aheadCard, m, enabled = s.dashboard) { s.aheadCard = it } },
        { m -> ToggleTile(NorthstarIcons.Route, "Bar", "The whole track by surface, with your position", s.aheadBar, m) { s.aheadBar = it } },
        { m -> ToggleTile(NorthstarIcons.Layers, "Unpaved", "Distance left on unpaved ways", s.aheadSurface, m) { s.aheadSurface = it } },
        { m -> ToggleTile(NorthstarIcons.Flag, "Arrival", "With the time left, at your own pace, without breaks", s.aheadArrival, m) { s.aheadArrival = it } },
    )
}
