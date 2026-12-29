package app.northstar.screen

import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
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
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator

/**
 * "Start" on a track: the rider picks the direction (forward or reversed) and where to join it – its start or the
 * nearest point from here ("start from here") – then either navigates there first (Offline or Online and the
 * profile – never automatic; the track is followed on arrival) or follows the track right away (joined at the
 * nearest point).
 */
@Composable
internal fun TrackStartDialog(key: String, tracks: TrackController, follow: (key: String?, reversed: Boolean) -> Unit, onOpenModule: (String) -> Unit, onDismiss: () -> Unit) {
    val (entry, track) = tracks.find(key)?.takeIf { it.second.points.isNotEmpty() } ?: run { LaunchedEffect(key) { onDismiss() }; return }
    val nav by LocationHub.state.collectAsState()
    val fix = currentFix(nav)
    val name = track.name.ifBlank { entry.title }
    var reversed by remember(key) { mutableStateOf(false) }
    var chosen by remember(key) { mutableStateOf<Boolean?>(null) }
    val start = TrackJoin.start(track, reversed, fix?.lat, fix?.lon)!!
    val nearest = fix?.let { TrackJoin.nearest(track, it.lat, it.lon) }
    // Already on the track: join it here, not at a start that may be far behind. The rider's own choice comes first
    val onTrack = nearest != null && nearest.distanceM < AT_TRACK_M
    val fromHere = chosen ?: onTrack
    val target = if (fromHere && nearest != null) nearest else start
    val toTarget = target.distanceM.takeIf { fix != null }

    ToolDialog("Start: $name", onDismiss, maxWidth = 640.dp) {
        // Direction: as recorded or reversed (end → start)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Forward", !reversed, Modifier.weight(1f)) { reversed = false }
            Choice("Reverse", reversed, Modifier.weight(1f)) { reversed = true }
        }
        // Join at the start or at the nearest point ("start from here")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("From the start", !fromHere, Modifier.weight(1f)) { chosen = false }
            Choice("From here", fromHere, Modifier.weight(1f)) { chosen = true }
        }
        ToolHint(
            when {
                toTarget == null -> "No GPS right now – navigation to the track needs a position."
                toTarget < AT_TRACK_M -> if (fromHere) "You are at the track." else "You are at the start of the track."
                fromHere -> "Nearest point of the track: ${distanceLabel(toTarget)} away"
                else -> "Start of the track${if (reversed) " (reversed)" else ""}: ${distanceLabel(toTarget)} away"
            },
        )
        // Navigation to the track stays in its place when there is nothing to navigate, only dimmed: the dialog keeps its
        // height, so the next tap hits what the rider aims at
        val away = toTarget != null && toTarget >= AT_TRACK_M
        val follow = @Composable {
            PanelButton(
                "Follow track now", if (away) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.primary,
                if (away) Color.White else MaterialTheme.colorScheme.onPrimary,
            ) {
                follow(key, reversed)
                onDismiss()
            }
        }
        follow()
        ToolHint(
            when {
                toTarget == null -> "Navigate there once there is GPS"
                !away -> "No navigation needed from here"
                fromHere -> "Or navigate to the nearest point first"
                else -> "Or navigate to the start first"
            },
        )
        Box {
            Column(
                // Dimmed: out of reach for the remote and screen readers too, not only for fingers
                if (away) Modifier else Modifier.alpha(0.35f).focusProperties { canFocus = false }.clearAndSetSemantics { },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProfileButton()
                val goal = RouteGoal(NamedPlace(name, if (fromHere) "Track" else "Track start", target.lat, target.lon), RouteNavigator.TrackRef(key, reversed, target.alongM))
                CloseWhenNavigating(goal, onDismiss)
                RouterButtons(goal, toTarget, onOpenModule = { onDismiss(); onOpenModule(it) }) { p ->
                    RouteNavigator.start(p, goal.destination, goal.then)
                    onDismiss()
                }
            }
            if (!away) Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } })
        }
    }
}

/** Closer than this counts as being at the track (or its start). */
private const val AT_TRACK_M = 150.0

/** One of two choices (direction, where to join): the chosen one tinted with the accent color. */
@Composable
private fun Choice(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    PanelButton(
        text, MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, modifier, selected, onClick,
    )
}
