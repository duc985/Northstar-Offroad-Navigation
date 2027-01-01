package app.northstar.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.JoinPoint
import app.northstar.core.nav.LeftTrack
import app.northstar.core.units
import app.northstar.modules.Modules
import app.northstar.routing.RoadBlocked
import app.northstar.routing.RouteNavigator
import app.northstar.routing.TrackDetour
import app.northstar.routing.WayBackCheck
import app.northstar.ui.FocusInk
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.buttonFace
import app.northstar.ui.frameAround
import app.northstar.ui.mapCard
import kotlin.math.abs

// After a fuel station the way back to the track that was left for it: a card on the map with the two places to join it
// again (routing/TrackDetour.kt). One tap, with the router that led to the station.

/** Gives [TrackDetour] the track from the list (after a restart), or lets it go when it was deleted. */
@Composable
internal fun TrackDetourSync(tracks: TrackController) {
    // The same for the way round a closed road
    val active by RouteNavigator.active.collectAsState()
    LaunchedEffect(active, tracks.entries) {
        active?.let { a -> if (a.leftAtM != null) a.then?.let { tracks.find(it.key) }?.let { RoadBlocked.bind(a, it.second) } }
    }
    val left by TrackDetour.state.collectAsState()
    val key = left?.track?.key ?: return
    LaunchedEffect(key, tracks.entries) {
        if (tracks.entries.isEmpty()) return@LaunchedEffect // not read yet
        tracks.find(key)?.let { TrackDetour.bind(it.second) } ?: TrackDetour.forget()
    }
}

/** The way back is offered: the rider isn't led anywhere and follows nothing. */
internal fun backOffered(tracks: TrackController): Boolean =
    TrackDetour.back.value != null && RouteNavigator.active.value == null && tracks.activeKey == null

/** On the map until it is used or closed. [byRemote]: the map alone, there the remote's frame doesn't reach the buttons, but A opens them. [onForget]: ✕, asks first. */
@Composable
internal fun BackToTrackCard(tracks: TrackController, byRemote: Boolean, onForget: () -> Unit, modifier: Modifier = Modifier) {
    val left by TrackDetour.state.collectAsState()
    val back by TrackDetour.back.collectAsState()
    val active by RouteNavigator.active.collectAsState()
    val enabled by Modules.enabled.collectAsState()
    val s = left ?: return
    if (back == null || active != null || tracks.activeKey != null) return
    Column(modifier.widthIn(max = 440.dp).mapCard().focusGroup().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Back to track", color = Color.White, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                val hint = if (byRemote && enabled.any { it.id == "remote" }) " · remote: A" else ""
                Text(s.name + hint, color = NorthstarColors.Muted, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Discard the way back", onClick = onForget),
                contentAlignment = Alignment.Center,
            ) { Icon(NorthstarIcons.Close, "Discard the way back", tint = Color.White) }
        }
        WaysBack()
    }
}

/** The same in a window of its own: with the remote on the map alone, and while still on the way to the station. */
@Composable
internal fun WaysBackDialog(tracks: TrackController, onForget: () -> Unit, onDismiss: () -> Unit) {
    val left by TrackDetour.state.collectAsState()
    val s = left ?: run { LaunchedEffect(Unit) { onDismiss() }; return }
    DisposableEffect(Unit) { RouteNavigator.choosingWayBack(true); onDispose { RouteNavigator.choosingWayBack(false) } }
    ToolDialog("Back to track", onDismiss, maxWidth = 520.dp) {
        ToolHint("Northstar leads you there and follows “${s.name}” again in the same direction.")
        // Stays open until the route is there, or for another try
        var asked by remember { mutableStateOf(false) }
        val busy by RouteNavigator.busy.collectAsState()
        LaunchedEffect(busy) {
            if (!asked || busy != null) return@LaunchedEffect
            asked = false
            if (RouteNavigator.active.value?.then?.isSame(s.track) == true) onDismiss()
        }
        WaysBack { if (RouteNavigator.busy.value == null) onDismiss() else asked = true }
        // The card's ✕, out of the remote's reach on the map alone; not on the way to the station
        if (backOffered(tracks)) PanelButton("Discard the way back", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, onClick = onForget)
    }
}

/** Where to join the track again: the nearest point first, unless it leaves out or repeats very much ([LeftTrack.nearestFirst])
 * or the road there leads past the turn-off ([WayBackCheck]). It says how much. */
@Composable
private fun WaysBack(onStart: () -> Unit = {}) {
    val back by TrackDetour.back.collectAsState()
    val busy by RouteNavigator.busy.collectAsState()
    val wayBack by RouteNavigator.wayBack.collectAsState()
    val b = back
    when {
        busy != null -> RoutingNow(busy!!)
        // For a moment on arrival: the buttons must not change places under the rider's finger
        wayBack == WayBackCheck.Result.CHECKING -> ToolHint("Comparing the ways back …")
        b == null -> ToolHint("No GPS position yet – routing needs one.")
        else -> {
            // Refuelled right beside the track: nothing to navigate
            val there = b.turnOff.distanceM < RouteNavigator.NEAR_M
            val turnOff = Way(
                if (there) "Follow track again" else "Where you turned off",
                if (there) "You are at the track" else "${units.shortDistance(b.turnOff.distanceM)} away", b.turnOff,
            )
            val nearest = b.nearest?.let { p ->
                val cost = if (b.skippedM < 0) "repeats" else "skips"
                Way("Nearest point", "${units.shortDistance(p.distanceM)} away · $cost ${units.shortDistance(abs(b.skippedM))} of track", p)
            }
            val ways = if (!there && LeftTrack.nearestFirst(b.skippedM) && wayBack != WayBackCheck.Result.VIA_TURN_OFF) listOfNotNull(nearest, turnOff) else listOfNotNull(turnOff, nearest)
            ways.forEachIndexed { i, w ->
                val first = i == 0
                WayBack(
                    w.title, w.note, if (first) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                    if (first) MaterialTheme.colorScheme.onPrimary else Color.White,
                ) { RouteNavigator.backToTrack(w.to); onStart() }
            }
        }
    }
}

/** In place of the buttons while the router works. */
@Composable
internal fun RoutingNow(text: String) {
    Text(text, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 4.dp))
    PanelButton("Cancel", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White) { RouteNavigator.cancelRouting() }
}

private class Way(val title: String, val note: String, val to: JoinPoint)

@Composable
private fun WayBack(title: String, note: String, background: Color, content: Color, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val ink = if (focused) FocusInk else content
    Column(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).buttonFace(shape, background, focused, false, null).clip(shape)
            .clickable(touch, frameAround(shape), role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = ink, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(note, color = ink, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 2)
    }
}
