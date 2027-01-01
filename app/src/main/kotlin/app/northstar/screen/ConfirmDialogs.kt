package app.northstar.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.northstar.core.gpx.Track
import app.northstar.fuel.FuelTrip
import app.northstar.routing.RouteNavigator
import app.northstar.routing.TrackDetour
import app.northstar.ui.NorthstarColors

// Questions before something the rider would only notice on the road. Windows of their own: the remote's frame moves
// inside, A presses and B closes them without doing anything.

/** Turning the followed track round asks once: "Reverse" is easily hit with gloves, and riding on the wrong way is worse than a second tap. */
@Composable
internal fun ReverseDialog(tracks: TrackController, onFollow: (key: String?, reversed: Boolean) -> Unit, onDismiss: () -> Unit) {
    val key = remember { tracks.activeKey }
    val reversed = remember { !tracks.activeReversed }
    // Ended or turned round meanwhile (arrived, the banner "Wrong direction"): nothing to ask any more
    val stale = key == null || tracks.activeKey != key || tracks.activeReversed == reversed
    LaunchedEffect(stale) { if (stale) onDismiss() }
    if (stale) return
    ToolDialog("Reverse direction?", onDismiss, maxWidth = 520.dp) {
        ToolHint("You are following this track. Northstar will guide you the other way round.")
        Answers("Keep direction", onDismiss, "Reverse now") { onDismiss(); onFollow(key, reversed) }
    }
}

/** "Stop following" on the GPX page and "End" in the trip box ask like the track info on the map. */
@Composable
internal fun StopDialog(tracks: TrackController, onStop: () -> Unit, onDismiss: () -> Unit) {
    val key = remember { tracks.activeKey }
    // Arrived or another track meanwhile: nothing to ask any more
    val stale = key == null || tracks.activeKey != key
    LaunchedEffect(stale) { if (stale) onDismiss() }
    if (stale) return
    val route = key == RouteNavigator.KEY
    ToolDialog(if (route) "End navigation?" else "Stop following?", onDismiss, maxWidth = 520.dp) {
        ToolHint(if (route) "You are on the way to your destination. Northstar will no longer guide you." else "You are following this track. Northstar will no longer guide you.")
        Answers(if (route) "Keep going" else "Keep following", onDismiss, if (route) "End now" else "Stop now", NorthstarColors.Danger, NorthstarColors.Night) { onDismiss(); onStop() }
    }
}

/** The play button of debug builds sits right beside "Start": on the road a simulated ride shows the rider somewhere else. */
@Composable
internal fun SimulateDialog(track: Track, onDismiss: () -> Unit, onStart: () -> Unit) {
    ToolDialog("Simulate a ride?", onDismiss, maxWidth = 520.dp) {
        ToolHint("For testing at the desk: the arrow moves along “${track.name}” by itself and no longer shows where you are.")
        Answers("Cancel", onDismiss, "Simulate", NorthstarColors.Warn, NorthstarColors.Night) { onDismiss(); onStart() }
    }
}

/** ✕ on the card "Back to track": once discarded, the place where the rider turned off is gone. */
@Composable
internal fun ForgetWayBackDialog(tracks: TrackController, onDismiss: () -> Unit) {
    val left by TrackDetour.state.collectAsState()
    // On the way back or on another track meanwhile: nothing to ask any more
    val stale = left == null || !backOffered(tracks)
    LaunchedEffect(stale) { if (stale) onDismiss() }
    if (stale) return
    ToolDialog("Discard the way back?", onDismiss, maxWidth = 520.dp) {
        ToolHint("Northstar then forgets where you turned off “${left?.name}”. The track itself stays on the GPX page.")
        Answers("Keep", onDismiss, "Discard", NorthstarColors.Danger, NorthstarColors.Night) { onDismiss(); TrackDetour.forget() }
    }
}

/** The routing files for a route came while the app was closed: it doesn't start by itself, the rider may want to go somewhere else by now. */
@Composable
internal fun RouteReadyDialog(tracks: TrackController) {
    val ready by RouteNavigator.ready.collectAsState()
    val goal = ready?.goal ?: return
    val gone = goal.then != null && tracks.find(goal.then.key) == null
    LaunchedEffect(gone) { if (gone) RouteNavigator.dropReady() }
    if (gone) return
    ToolDialog("Routing files are ready", { RouteNavigator.dropReady() }, maxWidth = 520.dp) {
        ToolHint("Start route to ${goal.destination.name}?")
        Answers("Not now", { RouteNavigator.dropReady() }, "Start route") { RouteNavigator.startReady() }
    }
}

/** "Filled up" in the settings asks like the button on the dashboard: a wrong tap would show a full tank. */
@Composable
internal fun FilledUpDialog(onDismiss: () -> Unit) {
    ToolDialog("Filled up?", onDismiss, maxWidth = 520.dp) {
        ToolHint("Northstar then reckons with a full tank.")
        Answers("Cancel", onDismiss, "Tank full", NorthstarColors.Trail, NorthstarColors.Night) { onDismiss(); FuelTrip.refuel() }
    }
}

/** Two large buttons; the one that changes nothing comes first. */
@Composable
internal fun Answers(
    no: String, onNo: () -> Unit, yes: String, color: Color = MaterialTheme.colorScheme.primary, textColor: Color = MaterialTheme.colorScheme.onPrimary,
    onYes: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelButton(no, MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, Modifier.weight(1f), onClick = onNo)
        PanelButton(yes, color, textColor, Modifier.weight(1f), onClick = onYes)
    }
}
