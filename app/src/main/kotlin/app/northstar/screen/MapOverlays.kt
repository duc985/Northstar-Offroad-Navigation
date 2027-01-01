package app.northstar.screen

import androidx.compose.ui.focus.focusRequester
import app.northstar.core.nav.FuelNotice
import app.northstar.core.nav.FuelLevel
import app.northstar.ui.frameAround
import app.northstar.ui.FocusInk
import app.northstar.ui.buttonFace
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import app.northstar.core.HomePage
import app.northstar.core.UprightLayout
import app.northstar.core.units
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import app.northstar.ui.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.northstar.ui.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.northstar.core.nav.FuelStation
import app.northstar.core.nav.NavState
import app.northstar.core.nav.SurfaceClass
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.location.ReplayControl
import app.northstar.map.NorthstarMap
import app.northstar.map.OverviewMap
import app.northstar.module.MapButton
import app.northstar.module.NorthstarModule
import app.northstar.settings.Settings
import app.northstar.core.nav.isAt
import app.northstar.ui.HintBox
import app.northstar.ui.TripActions
import app.northstar.ui.ElevationCard
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.MapNumber
import app.northstar.ui.NavPanel
import app.northstar.ui.mapCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Map buttons stay visible this long after a tap on the map or a button press. */
private const val CONTROLS_VISIBLE_MS = 10_000L
/** The route choice below the destination card closes after this long untouched. */
private const val ROUTE_CHOICE_VISIBLE_MS = 20_000L
/** Button bar: largest width, distance to the map's edges, inner distance at its ends. */
private val DOCK_MAX_WIDTH = 640.dp
private val DOCK_MARGIN = 8.dp
private val DOCK_PADDING = 8.dp
/** Width the map scale needs beside the menu bar; less room and the scale moves up over the bar. */
private val SCALE_BAR_ROOM = 160.dp
/** The dashboard needs this much height: speed and fuel panels above the rev bar and the button bar. */
private val DASH_MIN_HEIGHT = 480.dp

/** On the map a curve of the track is shown from here on. */
private const val HINT_FROM_M = 1500.0
/** Less than this is no overview of a track any more. */
private val OVERVIEW_MIN_HEIGHT = 100.dp

/** Lower maps (small phone on its side) have the cameras below each other. */
private val TILES_BESIDE_HEIGHT = 320.dp

/** The map's scale at the bottom right, with its margin. */
private val SCALE_BAR_HEIGHT = 14.dp

/** The menu bar (dock): hidden, a short tap on the map shows it for 10 s (every button press restarts the timer). */
@Stable
internal class DockState(showAtStart: Boolean = true) {
    /** 0 = not shown yet (with the dashboard the dock stays hidden at app start: its bar has all buttons). */
    internal var trigger by mutableLongStateOf(if (showAtStart) SystemClock.elapsedRealtime() else 0L)
    var visible by mutableStateOf(showAtStart)
        internal set

    fun show() { trigger = SystemClock.elapsedRealtime() }
}

/**
 * Everything on top of the map. Cards sit close to the screen edges, all with one width: speed, curve,
 * and cameras on the left (top group / bottom group in one column, so they never overlap), navigation data and below it
 * the elevation or the overview on the right, dock and banners at the bottom. The map's
 * scale bar is in the bottom right corner.
 */
@Composable
internal fun MapOverlays(
    map: NorthstarMap,
    nav: NavState?,
    gps: GpsStatus,
    settings: Settings,
    camera: MapCamera,
    tracks: TrackController,
    dock: DockState,
    overview: OverviewMap?,
    /** The status line has its strip right above: the dashboard panels start close below it. */
    statusShown: Boolean,
    simulating: Boolean,
    onMenu: () -> Unit,
    onMenuAt: (app.northstar.ui.MenuPage) -> Unit,
    onSettingsAt: (app.northstar.ui.SettingsSection?) -> Unit,
    onOpenModule: (String) -> Unit,
    onReload: () -> Unit,
    onFollow: (key: String?, reversed: Boolean) -> Unit,
    /** Crosshair tapped (map moved away from the position): the point menu for the middle of the map (screen/MapPoint.kt). */
    onPoint: () -> Unit = {},
    /** The point menu is open: no crosshair meanwhile (its pin marks the point). */
    pointOpen: Boolean = false,
    /** "Fuel nearby" tapped: its info with "Navigate here". */
    onFuel: (FuelStation) -> Unit = {},
    /** On the way to a fuel station: the ways back to the track left for it. */
    onWaysBack: () -> Unit = {},
    onForgetWay: () -> Unit = {},
    /** Saves the current position into "My POIs". */
    onWaypoint: () -> Unit = {},
) {
    LaunchedEffect(dock.trigger) { if (dock.trigger == 0L) return@LaunchedEffect; dock.visible = true; delay(CONTROLS_VISIBLE_MS); dock.visible = false }

    // Dashboard shows the map alone ("Map" in its button bar) instead of map + panels ("Home")
    var fullMap by rememberSaveable { mutableStateOf(false) }
    // Second dashboard: favorite apps and a widget instead of speed, fuel and rev bar ("Home" toggles, screen/AppsDashboard.kt)
    // In portrait "Home" goes through all pages below the map (screen/UprightDashboard.kt)
    var homePage by rememberSaveable { mutableStateOf(HomePage.RIDE) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var choosingTheme by rememberSaveable { mutableStateOf(false) }
    var backToTrack by rememberSaveable { mutableStateOf(false) }
    // "End" in the trip box asks first
    var ending by rememberSaveable { mutableStateOf(false) }
    // The three dots in the trip box, "Road blocked" and "Other route" from there
    var routeOptions by rememberSaveable { mutableStateOf(false) }
    var roadBlocked by rememberSaveable { mutableStateOf(false) }
    var otherRoute by rememberSaveable { mutableStateOf(false) }
    val trip = TripActions(savePlace = onWaypoint, end = { ending = true }, options = { routeOptions = true })
    // Destination (search result): pin on the map and a card with its distance
    val destination by app.northstar.search.Destination.place.collectAsState()
    // The map doesn't jump back to the position behind an open dialog
    SideEffect { camera.dialogOpen = pointOpen || searching || choosingTheme || backToTrack || ending || routeOptions || roadBlocked || otherRoute }
    LaunchedEffect(destination, map) { map.setDestination(destination) }
    // Route choice (profile, offline/online) below the destination card: opens for a newly chosen destination or a tap
    // on the card, closes once a route is followed or after a while untouched – the card itself stays until ✕
    var routeChoice by remember { mutableStateOf(false) }
    var routeChoiceFor by remember { mutableStateOf(destination) }
    var routeChoiceTouch by remember { mutableStateOf(0L) }
    val routeActive by app.northstar.routing.RouteNavigator.active.collectAsState()
    val routeProfile by app.northstar.routing.RouteNavigator.profile.collectAsState()
    LaunchedEffect(destination) {
        if (destination != routeChoiceFor) { routeChoiceFor = destination; routeChoice = destination != null; routeChoiceTouch = System.currentTimeMillis() }
    }
    LaunchedEffect(routeActive) { if (routeActive != null) routeChoice = false }
    // Stays open while a route is computed or its routing files are missing (until loaded, or "Not now"), and opens when offline routing failed: there it says why and what to do
    val routeBusy by app.northstar.routing.RouteNavigator.busy.collectAsState()
    val routeTooFar by app.northstar.routing.RouteNavigator.tooFar.collectAsState()
    val routeMissing by app.northstar.routing.RouteNavigator.missingFiles.collectAsState()
    val routeFiles = routeMissing?.takeIf { m -> destination?.let { m.goal.isSame(app.northstar.routing.RouteGoal(it)) } == true }?.names.orEmpty()
    // "Not now" for these files: also after the screen was built anew, until the rider asks for a route again
    var filesLater by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(routeTooFar, routeFiles) {
        if (routeFiles.isEmpty()) filesLater = ""
        if (routeTooFar != null || routeFiles.isNotEmpty() && routeFiles.joinToString() != filesLater) { routeChoice = true; routeChoiceTouch = System.currentTimeMillis() }
    }
    LaunchedEffect(routeChoice, routeChoiceTouch, routeProfile, routeBusy, routeFiles) { if (routeChoice && routeBusy == null && routeFiles.isEmpty()) { delay(ROUTE_CHOICE_VISIBLE_MS); routeChoice = false } }
    // Riding aid (screen/NearestFuelUi.kt): the nearest fuel station; with a followed track only if nearer than the next one on it
    val nearerFuel = besideTrack(rememberNearestFuel(map, nav, settings.nearestFuel && gps.gpsOk), nav, tracks.activeKey != null)
    // Riding aid: the range against the next fuel on the track; the warning on the map is hidden by a tap until it changes
    val fuelAhead = rememberFuelAhead(nav, tracks)
    // On the way to a fuel station the rider has chosen: another one only where the range doesn't reach it
    val toFuel = rememberFuelGoal(tracks) != null
    val nearestFuel = nearerFuel?.takeIf { !toFuel || fuelAhead?.level == FuelLevel.SHORT }
    val notice = if (settings.fuelWarning) FuelNotice.of(fuelAhead, nav?.nextFuel, onTheWay = toFuel) else null
    var noticeHidden by remember { mutableStateOf(false) }
    LaunchedEffect(notice?.level, notice?.distanceM == null) { noticeHidden = false }
    /** The next station on the track: its info with "Navigate here". */
    val openFuel = nav?.nextFuel?.let { f -> { onFuel(f.item) } }
    val changeTime = { settings.timeLeft = !settings.timeLeft }
    // Handlebar remote: on the dashboards the joystick moves a frame over the buttons (screen/RemoteFrame.kt)
    val frame = LocalRemoteFrame.current
    BoxWithConstraints(Modifier.fillMaxSize().background(NorthstarColors.Night).focusRequester(frame.mapButtons).frameArea(frame, frame.dashboard)) {
    // Landscape dashboard: map, speed and fuel panels side by side, rev bar and button bar below. Made for 7" tablets:
    // a phone in landscape (~390dp high) has no room for the panels above the bars – it gets the map and the button bar
    val dashFits = maxWidth > maxHeight && maxWidth >= 640.dp && maxHeight >= DASH_MIN_HEIGHT
    val dash = settings.dashboard && dashFits
    val dashPanels = dash && !fullMap
    // Portrait: map, a strip with speed, curve and engine, and one page below it; null where the map would get too small
    val navBottom = navigationBarBottom()
    val upright = if (settings.dashboard) UprightLayout.of(maxWidth.value, maxHeight.value, navBottom.value, LocalDensity.current.fontScale) else null
    val uprightPanels = upright != null && !fullMap
    val panels = dashPanels || uprightPanels
    // "Map" view: the map alone over the whole screen – the rev bar and button bar hide (back via the dock or Back)
    val barShown = dash && !fullMap
    SideEffect { frame.dashboardShown = panels }
    val page = homePage.shown(settings.appsDashboard)
    val apps = page == HomePage.APPS
    // Speed, curve and GPS state are in the riding dashboard's panels; the apps dashboard puts curve and GPS problems back on the map
    val dataPanels = uprightPanels || dashPanels && !apps
    androidx.activity.compose.BackHandler(enabled = (dash || upright != null) && fullMap) { fullMap = false }
    // Back on another page: to the riding dashboard
    androidx.activity.compose.BackHandler(enabled = dashPanels && apps || uprightPanels && page != HomePage.RIDE) { homePage = HomePage.RIDE }
    // Too small for a dashboard (or turned off) means no Back to it: leaving the "Map" view there means turning
    // the device lands on the dashboard again instead of a map with no way back
    val anyDash = dash || upright != null
    LaunchedEffect(anyDash) { if (!anyDash) fullMap = false }
    LaunchedEffect(fullMap) { if (fullMap) dock.show() }
    // The dashboard's buttons as the main screen's bottom row (screen/PortraitBar.kt): always in portrait, and on a
    // phone in landscape when the dashboard is on (there is no room for the panels)
    val portraitBar = !dash && (maxHeight > maxWidth || settings.dashboard)
    // Dashboard turned off, landscape: the map alone without any bar. The dock is the only way back, so it shows up as
    // soon as the menu is closed and carries "Back to dashboard" (where it fits) and "Settings"
    val mapOnly = !dash && !portraitBar
    LaunchedEffect(mapOnly) { if (mapOnly) { snapshotFlow { camera.menuOpen }.first { !it }; dock.show() } }
    val portraitBarHeight = upright?.bar?.dp ?: portraitBarHeight()
    val barHeight = if (apps || !settings.engineData) DASH_BUTTONS_HEIGHT else DASH_BAR_HEIGHT
    val upperHeight = if (uprightPanels) (upright.map + UprightLayout.GAP).dp else maxHeight - if (barShown) barHeight else if (portraitBar) portraitBarHeight else 0.dp
    val mapWidth = if (dashPanels) maxWidth * 0.40f else maxWidth
    val gap = if (panels) 8.dp else 0.dp
    val topGap = if (panels && statusShown) 3.dp else gap
    // The map draws beyond its bounds (oversized buffer so a rotated map fills the corners): clip it
    BoxWithConstraints(
        modifier = Modifier.width(mapWidth).height(upperHeight)
            .then(if (uprightPanels) Modifier.padding(start = gap, top = topGap, end = gap).clip(RoundedCornerShape(16.dp)) else if (dash) Modifier.padding(start = gap, top = topGap, bottom = gap).clip(RoundedCornerShape(if (panels) 16.dp else 0.dp)) else Modifier)
            // The portrait bar sits on the system navigation bar: the map's dock and cards need no room for it
            .then(if (portraitBar) Modifier.clipToBounds().consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
    ) {
        // Landscape/small screens: slightly smaller buttons; on narrow maps (dashboard) small enough that all fit
        val moduleButtons by app.northstar.modules.Modules.mapButtons.collectAsState(emptyList())
        val compact = maxHeight < 520.dp || maxWidth < 440.dp
        // Phone in landscape: no height for the bar in the card of the followed track
        val low = maxHeight < 420.dp
        val dockBack: (() -> Unit)? = when {
            dash && fullMap -> ({ fullMap = false })
            mapOnly && dashFits -> ({ settings.dashboard = true })
            else -> null
        }
        val dockSettings: (() -> Unit)? = if (mapOnly) ({ onSettingsAt(null) }) else null
        val fit = (minOf(DOCK_MAX_WIDTH, maxWidth - DOCK_MARGIN * 2) - DOCK_PADDING * 2) / (7 + moduleButtons.size + listOfNotNull(dockBack, dockSettings).size) - 1.dp
        val buttonSize = minOf(if (compact) 60.dp else 72.dp, fit).coerceAtLeast(40.dp)
        // Height of the menu bar while it is visible (other bottom elements move up by this much). Its place stays free while
        // the way back to the track is offered: those buttons must not move away under the rider's glove
        val waysBack by app.northstar.routing.TrackDetour.back.collectAsState()
        val wayBackOffered = waysBack != null && routeActive == null && tracks.activeKey == null
        val barLift by animateDpAsState(if (dock.visible || wayBackOffered) buttonSize + 44.dp else 0.dp, label = "barLift")

        AndroidView(factory = { map.view }, modifier = Modifier.fillMaxSize())
        // Off-track warning: a red frame around the map as long as the followed track is left
        if (settings.offTrackWarning && nav?.match?.offTrack == true && tracks.activeKey != null && tracks.activeKey != app.northstar.routing.RouteNavigator.KEY) {
            Box(Modifier.fillMaxSize().border(6.dp, Color(0xE6D50000), RoundedCornerShape(if (panels) 16.dp else 0.dp)))
        }
        // Map moved away from the position: crosshair in the middle, a tap opens the point menu (navigate, save as POI)
        // On the dashboards the remote's frame passes it by (cards and dock can cover it): there A without a frame opens the menu
        if (!camera.follow && !pointOpen) MapCrosshair(Modifier.align(Alignment.Center).then(if (panels) Modifier.notFramed() else Modifier), onPoint)

        val edge = 8.dp
        val cardWidth = if (maxWidth < 400.dp && !uprightPanels) 156.dp else 180.dp
        // The cards with names and figures (right) get wider with a large system font, or both are cut (the Nor7 runs at 1.3)
        val textCardWidth = if (maxWidth < UprightLayout.WIDE_FROM.dp) cardWidth else cardWidth * LocalDensity.current.fontScale.coerceIn(1f, 1.2f)
        // The dock only pushes the bottom cards up where it covers them (narrow screens)
        val dockWidth = minOf(DOCK_MAX_WIDTH, maxWidth - DOCK_MARGIN * 2)
        val density = LocalDensity.current
        val layoutDir = LocalLayoutDirection.current
        // The scale (bottom right) moves above the menu bar while the bar covers that corner (portrait, narrow maps)
        val scaleLift = if (dock.visible && (maxWidth - dockWidth) / 2 < SCALE_BAR_ROOM) buttonSize + 44.dp else 0.dp
        val scaleLiftPx = with(density) { scaleLift.roundToPx() }
        LaunchedEffect(scaleLiftPx) { map.liftScaleBar(scaleLiftPx) }
        val sideInset = with(density) {
            val i = WindowInsets.safeDrawing
            maxOf(i.getLeft(this, layoutDir), i.getRight(this, layoutDir)).toDp()
        }
        // Only on tall screens: in landscape there is no height to spare, the dock briefly covers a corner instead
        val dockCoversSides = maxHeight > maxWidth && (maxWidth - dockWidth) / 2 < sideInset + cardWidth + edge
        // Banners above the dock (wrong direction, next stage) span the width on narrow screens: the
        // bottom cards move up above them
        var bannerHeight by remember { mutableStateOf(0.dp) }
        // A panel that stays open (recording) must not hide the rider: the followed position moves up above it
        var bottomHeightPx by remember { mutableIntStateOf(0) }
        val coveredPx by animateIntAsState(if (bannerHeight > 0.dp) bottomHeightPx else 0, label = "covered")
        LaunchedEffect(coveredPx, map) { map.coverBottom(coveredPx, camera.follow) }
        
        // Tiles of modules (cameras): beside each other below the banners where the map is narrow, else in the column on the left –
        // on a phone on its side that one is full with the next turns, they are at the bottom right there
        val tilesBelow = panels || maxHeight > maxWidth
        val tilesRight = !tilesBelow && low
        // Those tiles are always there: the side cards stay above them
        val aboveBanners = if (tilesBelow && bannerHeight > 0.dp) bannerHeight + 16.dp else 0.dp
        val sideLift = (if (dockCoversSides) barLift else 0.dp) + aboveBanners

        // Dashboard: what is left of the followed track by surface (the full map has it in its card on the right), where
        // the other cards leave room for it – with the bar, else without
        val ahead = if (panels && settings.aheadCard && !(uprightPanels && page == HomePage.RIDE)) trackAhead(nav, tracks) else null
        // While the trip box is there, the destination and "End" are in it
        val leftTrack by app.northstar.routing.TrackDetour.state.collectAsState()
        val ownRoute = routeActive != null && tracks.activeKey == app.northstar.routing.RouteNavigator.KEY
        val tripBox = nav?.match != null && (!panels || ahead != null || uprightPanels && page == HomePage.RIDE)
        // Another destination chosen meanwhile is not the one the route leads to
        val target = destination?.takeIf { ownRoute && it == routeActive?.destination }
        // The trip box on the map alone has the way back to the track too; on the small maps the card leads there. Open choices are below the card
        val destinationCard = destination?.takeIf { target == null || !tripBox || routeChoice || panels && leftTrack != null }
        // A fuel station that is the destination: once is enough
        fun isDestination(s: FuelStation) = destination?.let { s.isAt(it.lat, it.lon) } == true
        val hints = rememberHints(nav)
        LeftCards(
            Modifier.align(Alignment.TopStart).safeDrawingPadding().fillMaxHeight().width(cardWidth + edge)
                .padding(start = edge, top = edge, bottom = edge + sideLift),
            optional = if (ahead == null) emptyList() else listOf(false, true).map { low -> { TrackAheadCard(ahead, aheadLines(settings, low), trip, Modifier.fillMaxWidth()) } },
            top = {
            // Top: speed (optional) – GPS problems are always shown; below it the next curve
            if ((!panels && settings.showSpeed) || ((!dataPanels || uprightPanels) && !gps.gpsOk)) SpeedCard(nav, gps)
            // The next two hints; the riding dashboards have them beside the speed. On a track those far away say nothing on the map
            if (!dataPanels && (ownRoute || gps.gpsOk)) hints?.takeIf { ownRoute || it.next.distanceM <= HINT_FROM_M }?.let { HintBox(it, Modifier.fillMaxWidth()) }
            // Destination with Navigate offline/online (screen/RouteUi.kt)
            destinationCard?.let { d ->
                DestinationCard(d, nav?.fix?.let { org.mapsforge.core.model.LatLong(it.lat, it.lon) }, onShow = {
                    camera.showPlace(d.lat, d.lon)
                    routeChoice = true; routeChoiceTouch = System.currentTimeMillis()
                }, modifier = Modifier.fillMaxWidth())
                if (routeChoice) RoutePanel(d, onOpenModule, onLater = { filesLater = routeFiles.joinToString(); routeChoice = false; app.northstar.routing.RouteNavigator.forgetWaiting() }, Modifier.fillMaxWidth(), onWaysBack)
            }
            },
            bottom = {
            // Bottom: tiles of modules (cameras)
            if (!tilesBelow && !tilesRight) ModuleTiles(sideBySide = false, Modifier.fillMaxWidth())
            },
        )

        // The fuel warning: in the fuel panel of the dashboard, else on the map – below the card of the track, or at the
        // bottom where that has no room (dashboard in portrait, apps, phone in landscape)
        val mapNotice = notice?.takeIf { !noticeHidden && !(dashPanels && !apps) }
        val noticeRight = !panels && !low
        // Top right: navigation data
        val match = nav?.match
        val elevation: (@Composable () -> Unit)? = tracks.trackData?.elevation?.takeIf { settings.elevationCard && match != null }
            ?.let { p -> { ElevationCard(p, match!!.alongM, tracks.activeReversed, Modifier.width(textCardWidth)) } }
        if (!panels) RightCards(
            Modifier.matchParentSize().safeDrawingPadding().padding(start = edge, end = edge, top = edge, bottom = edge + sideLift),
            leftWidth = cardWidth + 8.dp, scale = if (aboveBanners > 0.dp) 0.dp else SCALE_BAR_HEIGHT,
            // Side by side on a very low map they would cover the rider's own position
            tiles = if (tilesRight) ({ if (maxHeight >= TILES_BESIDE_HEIGHT) ModuleTiles(sideBySide = true) else ModuleTiles(sideBySide = false, Modifier.width(cardWidth)) }) else null,
            // Elevation or overview, never both. Not on the small map of a dashboard, like the speed, nor on a phone on its side:
            // there it would cover the track
            card = if (low) null else elevation ?: overview?.let { ov -> {
                AndroidView(
                    factory = { ov.view },
                    modifier = Modifier.size(cardWidth, if (compact) 140.dp else cardWidth).clip(RoundedCornerShape(16.dp)).border(2.dp, NorthstarColors.MapCard, RoundedCornerShape(16.dp)),
                )
            } },
            lowest = if (elevation == null) OVERVIEW_MIN_HEIGHT else null,
        ) {
            val onTrack = nav?.takeIf { tracks.activeKey != null && it.match != null }
            // One fuel station only: in the trip box, or on its own card without a box (and off the track, where the box leads back)
            val nearby = nearestFuel?.takeIf { !isDestination(it.station) }
            val inBox = onTrack?.match?.offTrack == false
            onTrack?.let { s ->
                NavPanel(
                    s, { -camera.rotation.floatValue }, offTrackLabel(tracks.activeKey), minWidth = textCardWidth,
                    onBackToTrack = backToTrackAction(tracks, settings) { backToTrack = true },
                    ahead = trackAhead(s, tracks), lines = aheadLines(settings, low),
                    place = target?.takeIf { destinationCard == null }?.name, onWaysBack = onWaysBack.takeIf { target != null && leftTrack != null }, actions = trip,
                    fuelColor = if (mapNotice != null || target != null && s.nextFuel?.let { isDestination(it.item) } == true) null else fuelColor(fuelAhead?.level), onFuel = onFuel, nearby = nearby,
                )
            }
            if (noticeRight) mapNotice?.let { FuelNoticeCard(it, Modifier.width(textCardWidth), openFuel) { noticeHidden = true } }
            nearby?.takeIf { !inBox }?.let { f ->
                NearestFuelCard(f, { -camera.rotation.floatValue }, Modifier.width(textCardWidth)) { onFuel(f.station) }
            }
        }

        Dock(
            dock, camera, map, settings, buttonSize, tracksOnMap(tracks),
            onMenu = { onMenuAt(app.northstar.ui.MenuPage.TRACKS) }, onSearch = { searching = true }, onLayers = { choosingTheme = true },
            onBack = dockBack, onSettings = dockSettings, moduleButtons = moduleButtons,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        // Dashboard: gear on the map opens the map settings; a phone in portrait has the way to the whole map there
        if (uprightPanels && upright.narrow) WholeMapButton(Modifier.align(Alignment.TopEnd).padding(end = edge, top = edge)) { fullMap = true }
        else if (panels) MapGear(Modifier.align(Alignment.TopEnd).padding(end = edge, top = edge).notFramed()) { onSettingsAt(app.northstar.ui.SettingsSection.MAP) }
        // Above the gear for a few seconds; it can still be tapped
        ModuleNotes(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(12.dp))

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottomHeightPx = it.height }.safeDrawingPadding()
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + barLift)
                .onSizeChanged { bannerHeight = with(density) { it.height.toDp() } },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            app.northstar.crash.CrashBanner()
            // A track, POI or search result is shown: it stays, so the way back must be in sight (the dock hides)
            if (camera.viewing && !pointOpen) Button(onClick = { camera.resumeFollow() }, modifier = Modifier.heightIn(min = 56.dp)) {
                Icon(NorthstarIcons.MyLocation, null, Modifier.size(24.dp)); Spacer(Modifier.width(10.dp)); Text("Back to my position", fontSize = 18.sp)
            }
            val activeKey = tracks.activeKey
            if (nav?.wrongDirection == true && activeKey != null) {
                Banner("Wrong direction", "Reverse track") { onFollow(activeKey, !tracks.activeReversed) }
            }
            if (!noticeRight) mapNotice?.let { FuelNoticeRow(it, Modifier.widthIn(max = 440.dp), openFuel) { noticeHidden = true } }
            BackToTrackCard(tracks, byRemote = !panels, onForget = onForgetWay)
            // End of a stage: offer the next track of the same file (ACT days, TET sections)
            val next = tracks.nextStage
            if (nav?.nearEnd == true && next != null) {
                Banner("Next: ${next.second.name}", "Follow", color = Color(0xF02E7D32)) { onFollow(next.first, tracks.activeReversed) }
            }
            tracks.stageAfter?.let { s ->
                Banner("Next: ${s.name}", "Follow", color = Color(0xF02E7D32), onClose = { tracks.stageAfter = null }) { onFollow(s.key, s.reversed) }
            }
            // Modules' panels (group ride: alerts from other riders, quick messages)
            val enabledModules by app.northstar.modules.Modules.enabled.collectAsState()
            for (m in enabledModules) androidx.compose.runtime.key(m.id) { m.MapPanel(app.northstar.modules.Modules.host) }
            if (tilesBelow) ModuleTiles(sideBySide = true, Modifier.align(Alignment.Start))
            if (simulating) {
                val context = LocalContext.current
                val replaying by LocationHub.replayingRide.collectAsState()
                val control by LocationHub.replayControl.collectAsState()
                val c = control
                if (replaying && c != null) ReplayBar(c) { NavService.stopSimulation(context) }
                else Button(onClick = { NavService.stopSimulation(context) }) { Text(if (replaying) "Stop replay" else "Simulated, not your position – stop") }
            }
        }
    }
    if (uprightPanels) UprightPanels(
        UprightData(nav, gps.gpsOk, tracks, settings, nearestFuel, { -camera.rotation.floatValue }, onSettingsAt, onFuel, backToTrackAction(tracks, settings) { backToTrack = true }, fuelAhead, trip),
        page, upright, Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = portraitBarHeight).fillMaxWidth(),
    )
    if (dashPanels && apps) AppsPanels(
        Modifier.align(Alignment.TopEnd).width(maxWidth - mapWidth).height(upperHeight).padding(start = gap, top = topGap, end = gap, bottom = gap),
    )
    if (dashPanels && !apps) DashPanels(
        nav, gps, tracks, settings.coolantWarnC, { -camera.rotation.floatValue }, onSettingsAt,
        Modifier.align(Alignment.TopEnd).width(maxWidth - mapWidth).height(upperHeight).padding(start = gap, top = topGap, end = gap, bottom = gap),
        onBackToTrack = backToTrackAction(tracks, settings) { backToTrack = true },
        nearestFuel = nearestFuel, onFuel = onFuel, fuelAhead = fuelAhead, notice = notice, timeLeft = settings.timeLeft, onTime = changeTime, tripBox = settings.aheadCard && nav?.match != null && tracks.activeKey != null, engine = settings.engineData,
    )
    if (ending) StopDialog(tracks, { if (routeActive != null) app.northstar.routing.RouteNavigator.stop() else onFollow(null, false) }) { ending = false }
    if (routeOptions) RouteOptionsDialog(tracks, onBlocked = { routeOptions = false; roadBlocked = true }, onOther = { routeOptions = false; otherRoute = true }) { routeOptions = false }
    if (roadBlocked) RoadBlockedDialog(tracks) { roadBlocked = false }
    if (otherRoute) OtherRouteDialog(tracks, map, settings) { otherRoute = false }
    if (searching) SearchDialog(map, camera, nav?.fix?.let { org.mapsforge.core.model.LatLong(it.lat, it.lon) }) { searching = false }
    if (choosingTheme) ThemeDialog(settings, onReload) { choosingTheme = false }
    if (backToTrack) BackToTrackDialog(tracks, onOpenModule) { backToTrack = false }
    val pages = HomePage.pages(settings.appsDashboard, upright != null)
    // Home: from the "Map" view back to the page shown last, on a page to the next one
    val onHome = { if (fullMap) fullMap = false else homePage = page.next(settings.appsDashboard, upright != null) }
    if (portraitBar) PortraitBar(
        onMenuAt, onSettingsAt, Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        upright?.let { BarPages(pages.indexOf(page), pages.size, fullMap, it.narrow, onHome) { fullMap = true } },
    )
    if (barShown) DashBar(
        fullMap, settings, if (settings.appsDashboard) (if (apps) 1 else 0) else null, !apps && settings.engineData,
        onHome, { fullMap = true }, onMenuAt, onSettingsAt,
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(barHeight),
    )
    }
}


/** Speed (option) – or the GPS problem, always: no permission / location off (tap opens the settings), searching, lost. */
@Composable
private fun SpeedCard(nav: NavState?, gps: GpsStatus) {
    val context = LocalContext.current
    val fixAction: ((Context) -> Unit)? = when {
        !gps.hasReceiver -> null
        !gps.hasPermission -> { c -> c.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))) }
        !gps.locationOn -> { c -> c.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        else -> null
    }
    Column(
        Modifier.fillMaxWidth().mapCard(if (gps.gpsOk) NorthstarColors.MapCard else NorthstarColors.Attention)
            .then(if (fixAction != null) Modifier.clickable { runCatching { fixAction(context) } } else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        if (gps.gpsOk && nav != null) {
            Text("${units.speed(nav.speedMps)}", color = Color.White, fontSize = 40.sp, style = MapNumber)
            val surface = nav.surface?.takeIf { it != SurfaceClass.UNKNOWN }?.name?.lowercase()
            Text(
                listOfNotNull(units.speedUnit, if (nav.fix.simulated) "SIM" else null, surface).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1,
            )
        } else {
            Text("GPS", color = NorthstarColors.Night, fontSize = 32.sp, style = MapNumber)
            Text(
                when {
                    !gps.hasReceiver && nav == null -> "not on this device"
                    !gps.hasPermission -> "no permission – tap"
                    !gps.locationOn -> "location off – tap"
                    nav == null -> "searching …"
                    else -> "lost"
                },
                color = NorthstarColors.Night, fontSize = 14.sp,
            )
        }
    }
}

/**
 * Menu bar: floating dock at the bottom edge, slides up for 10 s after a short tap on the map. Holds all map buttons:
 * GPX, search, map theme, buttons of the modules (record), north/track-up, follow position, zoom.
 */
@Composable
private fun Dock(
    dock: DockState, camera: MapCamera, map: NorthstarMap, settings: Settings, buttonSize: Dp,
    /** A track is visible or followed ([tracksOnMap]). */
    tracksShown: Boolean,
    onMenu: () -> Unit, onSearch: () -> Unit, onLayers: () -> Unit, modifier: Modifier,
    /** "Map" view of the dashboard, or dashboard turned off: back to the dashboard, leftmost. */
    onBack: (() -> Unit)? = null,
    /** No button bar on screen (dashboard turned off): the way into the settings. */
    onSettings: (() -> Unit)? = null,
    moduleButtons: List<Pair<NorthstarModule, MapButton>> = emptyList(),
) {
    val context = LocalContext.current
    /** Module button whose question is open. */
    var asking by remember { mutableStateOf<Pair<NorthstarModule, MapButton>?>(null) }
    asking?.let { (module, button) ->
        ToolDialog(button.confirm.orEmpty(), { asking = null }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("Cancel", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f)) { asking = null }
                PanelButton(button.description, button.color ?: MaterialTheme.colorScheme.primary, NorthstarColors.Night, Modifier.weight(1f)) {
                    asking = null; app.northstar.modules.Modules.onMapButton(module)
                }
            }
        }
    }
    AnimatedVisibility(
        visible = dock.visible,
        enter = slideInVertically(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(200)),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier.navigationBarsPadding().padding(horizontal = DOCK_MARGIN, vertical = 14.dp)
                .widthIn(max = DOCK_MAX_WIDTH).fillMaxWidth(),
            shape = RoundedCornerShape(36.dp),
            color = NorthstarColors.Night.copy(alpha = 0.94f),
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
        ) {
            val raised = MaterialTheme.colorScheme.surfaceContainerHighest
            Row(
                Modifier.fillMaxWidth().padding(horizontal = DOCK_PADDING, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                onBack?.let { back -> DockButton(NorthstarIcons.Back, "Back to dashboard", buttonSize, raised, onClick = back) }
                onSettings?.let { open -> DockButton(NorthstarIcons.Settings, "Settings", buttonSize, raised, onClick = open) }
                // GPX/POI manager (opens the menu's GPX page), search, map theme – then the map controls
                // Filled with the accent color only while a track is on the map
                DockButton(
                    NorthstarIcons.Route, "GPX tracks and POIs", buttonSize, if (tracksShown) MaterialTheme.colorScheme.primary else raised,
                    iconColor = if (tracksShown) MaterialTheme.colorScheme.onPrimary else Color.White, onClick = onMenu,
                )
                DockButton(NorthstarIcons.Search, "Search place", buttonSize, raised) { dock.show(); onSearch() }
                DockButton(NorthstarIcons.Layers, "Map theme", buttonSize, raised) { dock.show(); onLayers() }
                for ((module, button) in moduleButtons) {
                    DockButton(button.icon, button.description, buttonSize, button.color ?: raised, iconColor = if (button.color != null) NorthstarColors.Night else Color.White) {
                        dock.show()
                        if (button.confirm != null) asking = module to button else app.northstar.modules.Modules.onMapButton(module)
                    }
                }
                // Track-up ↔ north-up. The north needle shows where north is; if the map was turned
                // by hand, the first tap turns north back up.
                val trackUp = camera.trackUp
                DockButton(
                    if (trackUp) NorthstarIcons.TrackUp else NorthstarIcons.NorthUp, if (trackUp) "Track up" else "North up", buttonSize, raised,
                    iconRotation = if (trackUp) null else ({ camera.rotation.floatValue }),
                ) {
                    dock.show()
                    if (camera.toggleTrackUp(settings.compassWhenStanding)) {
                        Toast.makeText(context, "Track-up turns the map once you ride (GPS course)", Toast.LENGTH_SHORT).show()
                    }
                }
                DockButton(NorthstarIcons.MyLocation, "Follow position", buttonSize, raised, highlighted = !camera.follow) {
                    dock.show(); camera.resumeFollow(); map.tracks.setPin(null)
                }
                // Zoom out/in as one pill
                Row(Modifier.clip(RoundedCornerShape(50)).background(raised)) {
                    DockButton(NorthstarIcons.Remove, "Zoom out", buttonSize, Color.Transparent) { dock.show(); camera.manualZoom(-1) }
                    DockButton(NorthstarIcons.Add, "Zoom in", buttonSize, Color.Transparent) { dock.show(); camera.manualZoom(+1) }
                }
            }
        }
    }
}

/** Banner above the dock (wrong direction, off track …); [onClose] adds a ✕ that hides it. */
@Composable
internal fun Banner(text: String, action: String, color: Color = Color(0xF0D50000), onClose: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.background(color, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
        Button(onClick = onClick) { Text(action, maxLines = 1, softWrap = false) }
        if (onClose != null) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Hide", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(NorthstarIcons.Close, "Hide", tint = Color.White) }
        }
    }
}

/** A ride replay: time of the ride, slider to jump to another point, speed, stop. */
@Composable
private fun ReplayBar(control: ReplayControl, onStop: () -> Unit) {
    val position by control.positionMs.collectAsState()
    val duration = control.durationMs.coerceAtLeast(1L)
    // While the thumb is dragged it shows the dragged point; the jump happens when it is let go
    var dragged by remember(control) { mutableStateOf<Float?>(null) }
    var speed by remember(control) { mutableDoubleStateOf(control.speed) }
    val shownMs = dragged?.let { (it * duration).toLong() } ?: position
    Surface(
        // Wide: kept above the map's scale bar in the bottom right corner
        Modifier.padding(bottom = SCALE_BAR_CLEARANCE).widthIn(max = 520.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = NorthstarColors.Night.copy(alpha = 0.94f),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    REPLAY_CLOCK.format(Instant.ofEpochMilli(control.clockAt(shownMs))),
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                    onClick = {
                        speed = REPLAY_SPEEDS.firstOrNull { it > speed } ?: REPLAY_SPEEDS.first()
                        control.speed = speed
                    },
                ) { Text("${speed.toInt()}×", maxLines = 1, softWrap = false) }
                Button(onClick = onStop) { Text("Stop replay", maxLines = 1, softWrap = false) }
            }
            Slider(
                value = dragged ?: (position.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = { dragged = it },
                onValueChangeFinished = { dragged?.let { control.seek((it * duration).toLong()) }; dragged = null },
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

private val REPLAY_SPEEDS = listOf(1.0, 5.0, 20.0)
private val SCALE_BAR_CLEARANCE = 28.dp
private val REPLAY_CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

/** Round button of the menu bar; [highlighted] marks a paused state (follow mode off). */
@Composable
private fun DockButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    container: Color,
    highlighted: Boolean = false,
    iconColor: Color = Color.White,
    /** Read in the draw phase only, so a turning map doesn't recompose the screen. */
    iconRotation: (() -> Float)? = null,
    onClick: () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Box(
        // Transparent: the zoom buttons share one field
        Modifier.size(size).then(if (container == Color.Transparent && !focused) Modifier else Modifier.buttonFace(CircleShape, if (highlighted) NorthstarColors.Attention else container, focused, line = null)).clip(CircleShape)
            .clickable(touch, frameAround(CircleShape), role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, description, tint = if (focused) FocusInk else if (highlighted) NorthstarColors.Night else iconColor,
            modifier = Modifier.size(size * 0.45f).graphicsLayer { rotationZ = iconRotation?.invoke() ?: 0f },
        )
    }
}

@Composable
private fun MapGear(modifier: Modifier, onClick: () -> Unit) {
    app.northstar.ui.GearButton("Map settings", modifier, NorthstarColors.MapCard, onClick)
}