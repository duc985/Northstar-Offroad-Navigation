package app.northstar.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.route.RouteProfile
import app.northstar.core.units
import app.northstar.module.RouteProvider
import app.northstar.modules.Modules
import app.northstar.routing.RoadBlocked
import app.northstar.routing.RouteNavigator
import app.northstar.ui.ChoiceChips
import app.northstar.ui.FocusInk
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.buttonFace
import app.northstar.ui.frameAround

// Behind the three dots of the trip box: "Road blocked", the profile and what to avoid. Windows of their own, so the
// remote's frame moves inside and B closes them.

private val CHIP = 56.dp

/** [onBlocked], [onOther]: "Road blocked" and "Other route" have their own windows ([RoadBlockedDialog], [OtherRouteDialog]). */
@Composable
internal fun RouteOptionsDialog(tracks: TrackController, onBlocked: () -> Unit, onOther: () -> Unit, onDismiss: () -> Unit) {
    val active by RouteNavigator.active.collectAsState()
    val profile by RouteNavigator.profile.collectAsState()
    val avoid by RouteNavigator.avoid.collectAsState()
    val stale = tracks.activeKey == null
    LaunchedEffect(stale) { if (stale) onDismiss() }
    if (stale) return
    val route = active?.takeIf { tracks.activeKey == RouteNavigator.KEY }
    ToolDialog("Route options", onDismiss) {
        WayButtons(onBlocked, onOther.takeIf { route != null })
        val profiles = RouteProfile.entries
        ChoiceChips(profiles.map { it.label }, { profiles[it] == profile }, CHIP) { RouteNavigator.setProfile(profiles[it]) }
        ToolHint(profile.about + if (profile.offroad && route?.provider?.online == true) " Online routing knows only one offroad level." else "")
        Text("Avoid", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        val on = listOf(avoid.motorways, avoid.tolls, avoid.badWays)
        ChoiceChips(listOf("Motorways", "Toll roads", "Bad ways").mapIndexed { i, t -> if (on[i]) "✓ $t" else t }, { on[it] }, CHIP) {
            RouteNavigator.setAvoid(when (it) {
                0 -> avoid.copy(motorways = !avoid.motorways)
                1 -> avoid.copy(tolls = !avoid.tolls)
                else -> avoid.copy(badWays = !avoid.badWays)
            })
        }
        if (route == null) ToolHint("Your track stays as it is. This counts for ways to a track or destination and round a blocked road.")
        else {
            val changed = route.profile != profile || route.avoid.choice != avoid
            if (changed) PanelButton("Update route", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Modifier.heightIn(min = CHIP)) { onDismiss(); RouteNavigator.update() }
            else ToolHint("Your route uses these options.")
        }
    }
}

private val RouteProfile.about: String
    get() = when (this) {
        RouteProfile.ROAD -> "Paved roads, small ones before motorways."
        RouteProfile.OFFROAD_LIGHT -> "Firm gravel and farm tracks."
        RouteProfile.OFFROAD -> "Gravel and farm tracks, some of them soft."
        RouteProfile.OFFROAD_HARD -> "Looks for soft and rough tracks. Expect ruts, mud and rocks."
    }

/** What changes the way: "Road blocked" and, on a route, "Other route" ([onOther]), side by side where there is room. */
@Composable
private fun WayButtons(onBlocked: () -> Unit, onOther: (() -> Unit)?) = BoxWithConstraints {
    val blocked = @Composable { m: Modifier ->
        WayButton("Road blocked", "Finds a way round and shows the detour first", NorthstarColors.Warn, NorthstarColors.OnSignal, m, onBlocked) { NoEntry(Modifier.size(36.dp)) }
    }
    val other = @Composable { m: Modifier ->
        if (onOther != null) WayButton("Other route", "Shows a second way on the map", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, m, onOther) { ink ->
            Icon(NorthstarIcons.Route, null, Modifier.size(36.dp), tint = ink)
        }
    }
    if (onOther != null && maxWidth >= 500.dp) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        blocked(Modifier.weight(1f).fillMaxHeight()); other(Modifier.weight(1f).fillMaxHeight())
    } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { blocked(Modifier.fillMaxWidth()); other(Modifier.fillMaxWidth()) }
}

@Composable
private fun WayButton(title: String, hint: String, background: Color, content: Color, modifier: Modifier, onClick: () -> Unit, symbol: @Composable (ink: Color) -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    val ink = if (focused) FocusInk else content
    Row(
        modifier.heightIn(min = 64.dp).buttonFace(shape, background, focused, line = null).clip(shape)
            .clickable(touch, frameAround(shape), role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        symbol(if (focused) FocusInk else MaterialTheme.colorScheme.primary)
        Column {
            Text(title, color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(hint, color = ink, fontSize = 14.sp, lineHeight = 17.sp)
        }
    }
}

/** The traffic sign: red with a white bar. */
@Composable
private fun NoEntry(modifier: Modifier) = Canvas(modifier) {
    drawCircle(Color.White)
    drawCircle(Color(0xFFD50000), size.minDimension / 2 * 0.92f)
    val bar = Size(size.width * 0.62f, size.height * 0.18f)
    drawRoundRect(Color.White, Offset((size.width - bar.width) / 2, (size.height - bar.height) / 2), bar, CornerRadius(bar.height * 0.15f))
}

private val STRETCHES_M = listOf(100.0, 500.0, 2000.0)

/** How far the road ahead is closed, then the way round with its length: only "Take detour" changes the navigation. */
@Composable
internal fun RoadBlockedDialog(tracks: TrackController, onDismiss: () -> Unit) {
    val key = remember { tracks.activeKey }
    // Arrived, stopped or another track meanwhile: nothing to go round any more
    val stale = key == null || tracks.activeKey != key
    LaunchedEffect(stale) { if (stale) onDismiss() }
    DisposableEffect(Unit) { onDispose { RoadBlocked.drop() } }
    if (stale) return
    val enabled by Modules.enabled.collectAsState()
    val active by RouteNavigator.active.collectAsState()
    val state by RoadBlocked.state.collectAsState()
    val onRoute = key == RouteNavigator.KEY
    // The router of the route goes on; for a track the rider picks one, unless there is only one
    val routers = enabled.mapNotNull { it.routeProvider }.sortedBy { it.online }
    var picked by remember { mutableStateOf(routers.singleOrNull()) }
    val provider: RouteProvider? = if (onRoute) active?.provider else picked
    var stretch by rememberSaveable { mutableIntStateOf(1) }
    val name = tracks.activeTrack?.name.orEmpty()
    LaunchedEffect(provider, stretch) { provider?.let { RoadBlocked.search(it, key, name, STRETCHES_M[stretch]) } }
    ToolDialog("Road blocked", onDismiss) {
        ToolHint("How far is the road ahead closed?")
        ChoiceChips(STRETCHES_M.map(units::shortDistance), { it == stretch }, CHIP) { stretch = it }
        if (!onRoute && routers.size > 1) ChoiceChips(routers.map { it.label }, { routers[it] == picked }, CHIP) { picked = routers[it] }
        val found = state as? RoadBlocked.State.Found
        when (val s = state) {
            null -> if (provider == null) ToolHint(if (onRoute) "The route is not ready yet." else "Choose Offline or Online to find a way round.")
            RoadBlocked.State.Searching -> Result("Finding a way round …", null)
            is RoadBlocked.State.None -> Result("No way round", s.reason)
            is RoadBlocked.State.Found -> Result(
                if (s.extraM < 50) "Detour, no longer than before" else "Detour, ${units.shortDistance(s.extraM)} longer",
                units.longDistance(s.totalM) + if (onRoute) " to go" else " back to your track",
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelButton(if (onRoute) "Keep route" else "Keep track", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, Modifier.weight(1f).heightIn(min = CHIP), onClick = onDismiss)
            if (found != null) PanelButton("Take detour", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Modifier.weight(1f).heightIn(min = CHIP)) { RoadBlocked.take(); onDismiss() }
        }
    }
}

@Composable
private fun Result(text: String, more: String?) = Column(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalArrangement = Arrangement.Center) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    if (more != null) ToolHint(more)
}
