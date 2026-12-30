package app.northstar.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.northstar.routing.TrackDetour

// Which tracks the map draws: one rule for the map ([TrackSync]) and for the GPX button of the dock, so they never disagree.

/** Not switched off by its eye; the followed track and the one left for a fuel station ([leftKey]) are drawn even then. */
internal fun TrackController.isOnMap(key: String, leftKey: String?): Boolean = key !in hidden || key == activeKey || key == leftKey

/** At least one track is drawn on the map; POIs alone don't count. */
internal fun TrackController.anyOnMap(leftKey: String?): Boolean =
    entries.any { e -> e.gpx.tracks.indices.any { isOnMap(e.trackKey(it), leftKey) } }

@Composable
internal fun tracksOnMap(tracks: TrackController): Boolean {
    val left by TrackDetour.state.collectAsState()
    val shown by remember(tracks) { derivedStateOf { tracks.anyOnMap(left?.track?.key) } }
    return shown
}
