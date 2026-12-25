package app.northstar.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.northstar.core.nav.TrackJoin
import app.northstar.core.search.NamedPlace
import app.northstar.core.search.distanceLabel
import app.northstar.location.LocationHub
import app.northstar.routing.RouteNavigator

/**
 * "Start" on a track: the rider picks the direction (forward or reversed) and where to join it – its start or the
 * nearest point from here ("start from here") – then either navigates there first (Offline or Online and the
 * profile – never automatic; the track is followed on arrival) or follows the track right away (joined at the
 * nearest point).
 */
@Composable
internal fun TrackStartDialog(key: String, tracks: TrackController, follow: (key: String?, reversed: Boolean) -> Unit, onOpenModule: (String) -> Unit, onDismiss: () -> Unit) {
    val entry = tracks.entries.firstOrNull { e -> e.gpx.tracks.indices.any { e.trackKey(it) == key } }
    val track = entry?.let { e -> e.gpx.tracks.indices.firstOrNull { e.trackKey(it) == key }?.let { e.gpx.tracks[it] } }
    if (track == null || track.points.isEmpty()) { LaunchedEffect(key) { onDismiss() }; return }
    val nav by LocationHub.state.collectAsState()
    val fix = nav?.fix
    val name = track.name.ifBlank { entry.title }
    var reversed by remember(key) { mutableStateOf(false) }
    var fromHere by remember(key) { mutableStateOf(false) }
    val start = TrackJoin.start(track, reversed, fix?.lat, fix?.lon)!!
    val nearest = fix?.let { TrackJoin.nearest(track, it.lat, it.lon) }
    val target = if (fromHere && nearest != null) nearest else start
    val toTarget = target.distanceM.takeIf { fix != null }

    ToolDialog("Start: $name", onDismiss) {
        // Direction: as recorded or reversed (end → start)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Forward", !reversed, Modifier.weight(1f)) { reversed = false }
            Choice("Reverse", reversed, Modifier.weight(1f)) { reversed = true }
        }
        // Join at the start or at the nearest point ("start from here")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("From the start", !fromHere, Modifier.weight(1f)) { fromHere = false }
            Choice("From here", fromHere, Modifier.weight(1f)) { fromHere = true }
        }
        ToolHint(
            when {
                toTarget == null -> "No GPS position yet – navigation to the track needs one."
                toTarget < 150 -> if (fromHere) "You are at the track." else "You are at the start of the track."
                fromHere -> "Nearest point of the track: ${distanceLabel(toTarget)} away"
                else -> "Start of the track${if (reversed) " (reversed)" else ""}: ${distanceLabel(toTarget)} away"
            },
        )
        if (toTarget != null && toTarget >= 150) {
            OfflineReachHint(toTarget, failed = false)
            ProfileButton()
            ToolHint(if (fromHere) "Navigate to the nearest point, then follow the track" else "Navigate to the start, then follow the track")
            RouterButtons(onOpenModule = { onDismiss(); onOpenModule(it) }) { p ->
                RouteNavigator.start(p, NamedPlace(name, if (fromHere) "Track" else "Track start", target.lat, target.lon), RouteNavigator.TrackRef(key, reversed))
                onDismiss()
            }
        }
        PanelButton("Follow track now", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White) {
            follow(key, reversed)
            onDismiss()
        }
    }
}

/** One of two choices (direction, where to join): the chosen one in the accent color. */
@Composable
private fun Choice(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    PanelButton(
        text,
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
        modifier, onClick,
    )
}
