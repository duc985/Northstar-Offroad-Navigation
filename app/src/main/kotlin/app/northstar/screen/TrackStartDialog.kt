package app.northstar.screen

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.StartWay
import app.northstar.core.nav.TrackJoin
import app.northstar.core.nav.TrackStart
import app.northstar.core.search.NamedPlace
import app.northstar.core.search.distanceLabel
import app.northstar.core.units
import app.northstar.location.LocationHub
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator
import app.northstar.ui.ButtonSymbol
import app.northstar.ui.FocusInk
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.buttonFace
import app.northstar.ui.frameAround

/**
 * "Start" on a track: the rider picks the direction and how to get onto the track – navigation to its start or to its
 * nearest point, or no navigation at all. Each way says what it does, and below them is only the button that carries out
 * the chosen one: Offline or Online (never automatic; the track is followed on arrival) or "Follow track now".
 */
@Composable
internal fun TrackStartDialog(key: String, tracks: TrackController, follow: (key: String?, reversed: Boolean) -> Unit, onOpenModule: (String) -> Unit, onDismiss: () -> Unit) {
    val (entry, track) = tracks.find(key)?.takeIf { it.second.points.isNotEmpty() } ?: run { LaunchedEffect(key) { onDismiss() }; return }
    val nav by LocationHub.state.collectAsState()
    val fix = currentFix(nav)
    val name = track.name.ifBlank { entry.title }
    var reversed by remember(key) { mutableStateOf(false) }
    var chosen by remember(key) { mutableStateOf<StartWay?>(null) }
    // The remote's frame: A on a way takes it to the button that starts, so A again is enough
    var picks by remember(key) { mutableIntStateOf(0) }
    val go = remember { FocusRequester() }
    val start = TrackJoin.start(track, reversed, fix?.lat, fix?.lon)!!
    val nearest = fix?.let { TrackJoin.nearest(track, it.lat, it.lon) }
    val startM = start.distanceM.takeIf { fix != null }
    val way = TrackStart.way(chosen, startM, nearest?.distanceM)
    val skippedM = nearest?.let { if (reversed) track.lengthMeters - it.alongM else it.alongM }

    val fontScale = LocalDensity.current.fontScale
    // Height counted in lines of text: a large system font leaves as little room as a low screen
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val height = screenHeight / fontScale

    ToolDialog("Start: $name", onDismiss, maxWidth = WIDTH * (fontScale / USUAL_LARGE_FONT).coerceAtLeast(1f)) {
        val input = LocalInputModeManager.current // the one of this window
        LaunchedEffect(picks) { if (picks > 0 && input.inputMode == InputMode.Keyboard) runCatching { go.requestFocus() } }
        // Direction: as recorded or reversed (end → start)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Forward", !reversed, Modifier.weight(1f)) { reversed = false }
            Choice("Reverse", reversed, Modifier.weight(1f)) { reversed = true }
        }
        val atTrack = nearest != null && nearest.distanceM < TrackStart.AT_TRACK_M
        BoxWithConstraints {
            val wide = maxWidth >= SIDE_BY_SIDE * fontScale || height < LOW_WIDE && maxWidth >= SQUEEZED
            // Little room: no question and no symbols, or the button that starts is below the edge
            val hints = !wide || height >= NO_HINTS && screenHeight >= NO_HINTS_DP
            val low = height < if (wide) LOW_WIDE else LOW_NARROW
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!low) ToolHint("How do you want to get to the track?")
                Ways(wide) { w, modifier ->
                    WayTile(
                        w, if (w == StartWay.FOLLOW && atTrack) "Follow from here" else w.title, wayNote(w, startM, nearest?.distanceM, skippedM, if (wide) "\n" else ", "),
                        w == way, TrackStart.isOffered(w, startM, nearest?.distanceM), upright = wide, symbol = !low, modifier,
                    ) { chosen = w; picks++ }
                }
                // Both stay in place, only the chosen one is there for eyes, fingers and the remote: the dialog keeps its height
                Box {
                    val target = if (way == StartWay.TO_NEAREST && nearest != null) nearest else start
                    val goal = RouteGoal(NamedPlace(name, if (way == StartWay.TO_NEAREST) "Track" else "Track start", target.lat, target.lon), RouteNavigator.TrackRef(key, reversed, target.alongM))
                    CloseWhenNavigating(goal, onDismiss)
                    Column(Modifier.thereIf(way != StartWay.FOLLOW), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (hints) ToolHint("Route there, then follow the track")
                        ProfileAndRouters(wide) {
                            RouterButtons(goal, target.distanceM.takeIf { fix != null }, onOpenModule = { onDismiss(); onOpenModule(it) }, first = if (way == StartWay.FOLLOW) Modifier else Modifier.focusRequester(go)) { p ->
                                RouteNavigator.start(p, goal.destination, goal.then)
                                onDismiss()
                            }
                        }
                    }
                    if (way == StartWay.FOLLOW) Column(Modifier.matchParentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (hints) Box(Modifier.weight(1f)) { ToolHint(if (atTrack) "No navigation needed" else if (wide) "No route and no turns until you are on the track" else "No route and no turns until you are on the track, only the red line and arrow") }
                        PanelButton("Follow track now", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Modifier.heightIn(min = 56.dp).focusRequester(go)) {
                            follow(key, reversed)
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

/** The three ways: side by side where there is room, else one below the other. */
@Composable
private fun Ways(wide: Boolean, tile: @Composable (StartWay, Modifier) -> Unit) {
    if (wide) Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (w in StartWay.entries) tile(w, Modifier.weight(1f).fillMaxHeight()) }
    else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (w in StartWay.entries) tile(w, Modifier) }
}

@Composable
private fun ProfileAndRouters(wide: Boolean, routers: @Composable () -> Unit) {
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) { Box(Modifier.weight(1f)) { ProfileButton(Modifier.heightIn(min = 56.dp)) }; Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(12.dp)) { routers() } }
    else { ProfileButton(); routers() }
}

/** Under the name of a way: how far it is, or why it can't be chosen. */
private fun wayNote(way: StartWay, startM: Double?, nearestM: Double?, skippedM: Double?, then: String): String = when (way) {
    StartWay.TO_START -> when {
        startM == null -> "Needs GPS"
        startM < TrackStart.AT_TRACK_M -> "You are there"
        else -> "${distanceLabel(startM)} away"
    }
    StartWay.TO_NEAREST -> when {
        nearestM == null -> "Needs GPS"
        nearestM < TrackStart.AT_TRACK_M -> "You are there"
        else -> "${distanceLabel(nearestM)} away" + if (skippedM != null && skippedM >= SKIP_SHOWN_M) "${then}skips ${units.longDistance(skippedM)}" else ""
    }
    StartWay.FOLLOW -> if (nearestM != null && nearestM < TrackStart.AT_TRACK_M) "You are at the track" else "Only a red line to the track"
}

/** One way onto the track: what it does and how far it is. */
@Composable
private fun WayTile(way: StartWay, title: String, note: String, selected: Boolean, offered: Boolean, upright: Boolean, symbol: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val face = modifier.fillMaxWidth().heightIn(min = 64.dp).alpha(if (offered) 1f else 0.4f)
        .buttonFace(shape, MaterialTheme.colorScheme.surfaceContainerHighest, focused, selected, null).clip(shape)
        .selectable(selected, touch, frameAround(shape), enabled = offered, role = Role.RadioButton, onClick = onClick).padding(8.dp)
    val words = @Composable { m: Modifier ->
        Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = if (focused) FocusInk else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 19.sp)
            Text(note, color = if (focused) FocusInk else NorthstarColors.Muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
    val icon = @Composable { if (symbol) ButtonSymbol(way.icon, null, focused, selected) }
    if (upright) Column(face, verticalArrangement = Arrangement.spacedBy(8.dp)) { icon(); words(Modifier) }
    else Row(face, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { icon(); words(Modifier.weight(1f)) }
}

private val StartWay.title get() = when (this) {
    StartWay.TO_START -> "Navigate to the start"
    StartWay.TO_NEAREST -> "Navigate to the nearest point"
    StartWay.FOLLOW -> "Follow without navigation"
}

private val StartWay.icon: ImageVector get() = when (this) {
    StartWay.TO_START -> NorthstarIcons.Flag
    StartWay.TO_NEAREST -> NorthstarIcons.Pin
    StartWay.FOLLOW -> NorthstarIcons.Route
}

/** Not [there]: keeps its place, but is out of reach for eyes, fingers, the remote and screen readers. */
@Composable
private fun Modifier.thereIf(there: Boolean): Modifier = if (there) this else alpha(0f).focusProperties { canFocus = false }.clearAndSetSemantics { }
    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } }

/** Width of the window; wider only for a font larger than [USUAL_LARGE_FONT] (the Nor7's). */
private val WIDTH = 560.dp
private const val USUAL_LARGE_FONT = 1.3f
/** Room for three ways side by side (with the usual system font). */
private val SIDE_BY_SIDE = 390.dp
/** … and on a low screen with a large font. */
private val SQUEEZED = 480.dp
/** Screens lower than this have no room to spare: with the ways side by side, or one below the other. */
private const val LOW_WIDE = 400f
private const val LOW_NARROW = 620f
/** Lower still: only the buttons. */
private const val NO_HINTS = 300f
private const val NO_HINTS_DP = 400
/** Less than this skipped at the beginning isn't worth a word. */
private const val SKIP_SHOWN_M = 500.0

/** One of two directions: the chosen one tinted with the accent color. */
@Composable
private fun Choice(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    PanelButton(
        text, MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, modifier, selected, onClick,
    )
}
