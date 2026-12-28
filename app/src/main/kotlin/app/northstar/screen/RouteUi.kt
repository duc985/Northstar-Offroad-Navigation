package app.northstar.screen

import app.northstar.ui.NorthstarColors
import app.northstar.ui.frameAround
import app.northstar.ui.FocusInk
import app.northstar.ui.buttonFace
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import app.northstar.ui.framedOnFocus
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import app.northstar.ui.depth
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.nav.NavState
import app.northstar.core.nav.RoundaboutPass
import app.northstar.core.route.RouteProfile
import app.northstar.core.search.NamedPlace
import app.northstar.location.LocationHub
import app.northstar.module.NorthstarModule
import app.northstar.module.RouteProvider
import app.northstar.modules.Modules
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator
import app.northstar.routing.TrackDetour
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.Switch
import app.northstar.ui.RoundaboutCard
import app.northstar.ui.RoundaboutRow
import app.northstar.ui.TurnCard
import app.northstar.ui.mapCard
import kotlin.math.abs

/**
 * Keeps the track list in line with [RouteNavigator]: a new route is followed, a stopped one is no longer;
 * picking another track ends the route. Shows the router's messages.
 */
@Composable
internal fun RouteSync(tracks: TrackController, follow: (key: String?, reversed: Boolean) -> Unit) {
    val context = LocalContext.current
    val request by RouteNavigator.followRequest.collectAsState()
    val active by RouteNavigator.active.collectAsState()
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        tracks.reload()
        if (!RouteNavigator.takeRequest(r)) return@LaunchedEffect
        if (r.key != null) { follow(r.key, r.reversed); tracks.resumeAtM = r.alongM }
        else if (tracks.activeKey == RouteNavigator.KEY) follow(null, false)
    }
    // The rider follows another track (or stops following): the navigation to the destination ends
    LaunchedEffect(tracks.activeKey) {
        if (active != null && tracks.activeKey != RouteNavigator.KEY && RouteNavigator.followRequest.value?.key != tracks.activeKey) {
            RouteNavigator.stop()
        }
    }
    LaunchedEffect(Unit) {
        RouteNavigator.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
}

/** The router's hints for a roundabout begin up to this far before the ring. */
private const val HINT_BEFORE_M = 45.0

/** The exit to show everywhere: the router's number while its route is followed, else the one counted on the map. */
@Composable
internal fun shownExit(nav: NavState, pass: RoundaboutPass): Int? {
    val active by RouteNavigator.active.collectAsState()
    val match = nav.match ?: return pass.exit
    // Only of this very route: on another track the same distance is another place
    val guidance = active?.guidance?.takeIf { !nav.reversed && abs(it.lengthM - match.doneM - match.remainingM) < 1 }
    return guidance?.exitWithin(pass.startM - HINT_BEFORE_M, pass.endM + 5) ?: pass.exit
}

/** Next turn while the route is followed; [small]: on the dashboard's map. */
@Composable
internal fun RouteTurnCard(nav: NavState?, tracks: TrackController, small: Boolean, modifier: Modifier = Modifier) {
    val active by RouteNavigator.active.collectAsState()
    val a = active ?: return
    val match = nav?.match ?: return
    // Only once the engine follows this very route (a recalculated one is swapped in a moment later)
    if (tracks.activeKey != RouteNavigator.KEY || tracks.activeTrack?.points?.size != a.route.points.size) return
    val next = a.guidance.ahead(match.alongM) ?: return
    // At a roundabout: its symbol. The router often splits it up ("slight right", then "exit 3" 12 m later) or doesn't name it
    nav.nextRoundabout?.takeIf { it.pass.startM - HINT_BEFORE_M <= match.alongM + next.distanceM }?.let { r ->
        val exit = shownExit(nav, r.pass)
        if (small) RoundaboutRow(r.pass, exit, r.distanceM, modifier) else RoundaboutCard(r.pass, exit, r.distanceM, modifier)
        return
    }
    TurnCard(next, modifier)
}

/**
 * Below the destination card: the rider picks the router (offline/online symbol – never automatic) and the profile;
 * while navigating: stop. A router whose function is switched off opens its settings page instead ([onOpenModule]).
 * [onLater]: "Not now" for the download of missing routing files.
 */
@Composable
internal fun RoutePanel(destination: NamedPlace, onOpenModule: (String) -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier, /** The ways back to the track left for a fuel station. */ onWaysBack: () -> Unit = {}) {
    val active by RouteNavigator.active.collectAsState()
    val busy by RouteNavigator.busy.collectAsState()
    val tooFar by RouteNavigator.tooFar.collectAsState()
    val missing by RouteNavigator.missingFiles.collectAsState()
    val nav by LocationHub.state.collectAsState()
    val distance = nav?.fix?.let { distanceMeters(GeoPoint(it.lat, it.lon), GeoPoint(destination.lat, destination.lon)) }
    val a = active
    // Scrolls where the map is too low for all of it: nothing is out of reach
    Column(modifier.mapCard().verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            busy != null -> {
                Text(busy!!, color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(6.dp))
                PanelButton("Cancel", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White) { RouteNavigator.cancelRouting() }
            }
            a != null && a.destination == destination -> {
                Text(listOf(a.provider.label, a.profile.label, a.avoid.label).filter { it.isNotEmpty() }.joinToString(" · "), color = NorthstarColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
                val left by TrackDetour.state.collectAsState()
                if (left != null) PanelButton("Back to track", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, onClick = onWaysBack)
                PanelButton("Stop navigation", Color(0xFFD50000), Color.White) { RouteNavigator.stop() }
            }
            else -> {
                // Stays until the next try: the rider may not look at the screen when the offline router gives up
                // Files missing: what to do about it comes first, in the narrow card there is no room for more
                val noFiles = missing?.goal?.isSame(RouteGoal(destination)) == true
                if (!noFiles) {
                    ProfileButton()
                    Text("Navigate", color = NorthstarColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
                }
                RouterButtons(RouteGoal(destination), distance, onOpenModule, failed = tooFar == destination, onLater = onLater, offline = !noFiles) { RouteNavigator.start(it, destination) }
            }
        }
    }
}

/**
 * The routing profile by its name; a tap lists the other profiles to choose from and the switches "Avoid motorways"
 * and "Avoid toll roads" (they stay open to set both; the choice is shown under the button).
 */
@Composable
internal fun ProfileButton() {
    val profile by RouteNavigator.profile.collectAsState()
    val avoid by RouteNavigator.avoid.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    Box {
        Column {
            PanelButton("${profile.label} ▾", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White) { choosing = true }
            if (avoid.any) {
                Text(avoid.label.replaceFirstChar { it.uppercase() }, color = NorthstarColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
        }
        DropdownMenu(choosing, onDismissRequest = { choosing = false }) {
            for (p in RouteProfile.entries) if (p != profile) {
                DropdownMenuItem(
                    text = { Text(p.label, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                    onClick = { RouteNavigator.setProfile(p); choosing = false },
                    modifier = Modifier.heightIn(min = 52.dp).framedOnFocus(RectangleShape),
                )
            }
            AvoidItem("Avoid motorways", avoid.motorways) { RouteNavigator.setAvoid(avoid.copy(motorways = it)) }
            AvoidItem("Avoid toll roads", avoid.tolls) { RouteNavigator.setAvoid(avoid.copy(tolls = it)) }
        }
    }
}

/** A switch line in the profile menu; a tap anywhere on the line toggles it. */
@Composable
private fun AvoidItem(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(text, fontSize = 16.sp) },
        trailingIcon = { Switch(on, null) },
        onClick = { onChange(!on) },
        modifier = Modifier.heightIn(min = 52.dp).framedOnFocus(RectangleShape),
    )
}

/**
 * One button per routing function (offline first), symbol and name: device = offline, cloud = online. A switched-on one
 * starts the route ([onStart]); a switched-off one is shown dimmed and opens its settings page ([onOpenModule]). Above them
 * what stands in the way of offline routing: too far ([distanceM], straight line; [failed] = it just gave up), files missing.
 * [offline] = false leaves its button out: without the files it can only fail, and the route starts by itself once they are there.
 */
@Composable
internal fun RouterButtons(
    goal: RouteGoal, distanceM: Double?, onOpenModule: (String) -> Unit, failed: Boolean = false, onLater: (() -> Unit)? = null,
    offline: Boolean = true, onStart: (RouteProvider) -> Unit,
) {
    val enabled by Modules.enabled.collectAsState()
    val routers = Modules.all.filter { m -> m.routeProvider?.let { it.online || offline } == true }.sortedBy { it.routeProvider!!.online }
    OfflineReachHint(distanceM, failed)
    MissingRoutingFiles(goal, onLater)
    BoxWithConstraints {
        val button = @Composable { m: NorthstarModule, modifier: Modifier ->
            val p = m.routeProvider!!
            val on = m in enabled
            RouterButton(
                if (p.online) NorthstarIcons.Online else NorthstarIcons.Offline, p.label, if (on) null else "off · tap to set up",
                if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                if (on) MaterialTheme.colorScheme.onPrimary else Color(0xFFB0BEC5),
                modifier,
            ) { if (on) onStart(p) else onOpenModule(m.id) }
        }
        // Side by side only where the names fit: in the card on the map one below the other
        if (maxWidth < SIDE_BY_SIDE_WIDTH * LocalDensity.current.fontScale) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (m in routers) button(m, Modifier) }
        else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (m in routers) button(m, Modifier.weight(1f)) }
    }
}

private val SIDE_BY_SIDE_WIDTH = 230.dp

@Composable
private fun RouterButton(icon: ImageVector, label: String, note: String?, background: Color, content: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).depth(RoundedCornerShape(12.dp), background, null).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, null, Modifier.size(26.dp), tint = content)
        Column {
            Text(label, color = content, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false)
            if (note != null) Text(note, color = content, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun PanelButton(text: String, background: Color, content: Color, modifier: Modifier = Modifier, /** The chosen one of several. */ selected: Boolean = false, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).buttonFace(shape, background, focused, selected, null).clip(shape)
            .clickable(touch, frameAround(shape), role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (focused) FocusInk else content, fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}
