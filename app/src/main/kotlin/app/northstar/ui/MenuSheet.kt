package app.northstar.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import app.northstar.screen.LocalRemoteFrame
import app.northstar.screen.frameArea
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.northstar.module.NorthstarModule
import app.northstar.module.ModuleHost
import app.northstar.BuildConfig
import app.northstar.R
import app.northstar.core.gpx.BoundingBox
import app.northstar.core.gpx.Track
import app.northstar.gpx.GpxRepository
import app.northstar.core.download.DemTiles
import app.northstar.map.MapStorage
import app.northstar.map.TerrainUsage
import app.northstar.settings.NightMode
import app.northstar.settings.Settings
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pages of the menu. Two top pages – GPX ([TRACKS]) and [SETTINGS] – the rest are sub-pages of the settings.
 * An enum is saveable, so a map reload (activity recreate) keeps the page open.
 */
enum class MenuPage { TRACKS, SETTINGS, MAPS, DOWNLOAD, MODULES, MODULE, ABOUT }

/** How deep a page is (for the slide direction): top pages 0, settings sub-pages 1, a module's own page 2. */
private val MenuPage.depth get() = when (this) { MenuPage.TRACKS, MenuPage.SETTINGS -> 0; MenuPage.MODULE -> 2; else -> 1 }

/** The module list and the open module page ([openId]). */
class ModulesUi(
    val all: List<NorthstarModule>,
    val enabled: List<NorthstarModule>,
    val host: ModuleHost,
    val openId: String?,
    val onOpen: (String) -> Unit,
    val onToggle: (NorthstarModule, Boolean) -> Unit,
)

/** How far along the followed track the rider is, and the next fuel station ahead (from the navigation). */
class TrackProgress(val doneM: Double, val remainingM: Double, val nextFuelM: Double? = null, val nextFuelName: String? = null)

/** What the track page can do. */
class TrackActions(
    val onImport: () -> Unit,
    /** Show/hide tracks on the map (one track or all tracks of a file). */
    val onToggle: (keys: List<String>, visible: Boolean) -> Unit,
    val onZoomTo: (BoundingBox) -> Unit,
    /** Deletes the file's tracks or its POIs; the other half stays. */
    val onDelete: (GpxRepository.Entry, app.northstar.core.gpx.GpxPart) -> Unit,
    /** Follow a track; null stops following. */
    val onFollow: (key: String?) -> Unit,
    val onReverse: () -> Unit,
    /** Debug builds only: replay a track as a simulated ride. */
    val onSimulate: ((Track) -> Unit)?,
    /** What the map and terrain data say about a track (ⓘ on the tracks page); may take a few seconds. */
    val onInfo: suspend (Track) -> TrackSummary? = { null },
    /** Colors chosen for single tracks (track key → color), and choosing one (0 = automatic). */
    val colors: Map<String, Int> = emptyMap(),
    val onColor: (key: String, color: Int) -> Unit = { _, _ -> },
    /** The synced folder (tracks/poi/recordings kept in step by a sync app); null = not offered. */
    val sync: SyncFolderUi? = null,
    /** Give a file (track or POI file) a new name; null = not offered. */
    val onRename: ((GpxRepository.Entry, String) -> Unit)? = null,
    /** List order: newest first instead of by name. */
    val sortByDate: Boolean = false,
    val onSortByDate: (Boolean) -> Unit = {},
    /** Add a POI found by the search ("+ POI" on the GPX page); null = not offered. */
    val onAddPoi: (() -> Unit)? = null,
    /** Shows one POI in the middle of the map. */
    val onShowPoi: (app.northstar.core.gpx.Waypoint) -> Unit = {},
    /** File name of "My POIs": its row has no buttons of its own, only its POIs do. */
    val ownPoiFile: String? = null,
    /** Subfolder of a file in the sync folder (local file name → "Day 1"): such files are grouped under it. */
    val folders: Map<String, String> = emptyMap(),
    /** Color of the own POIs on the map (Settings › POIs), also for their symbols in the list. */
    val poiColor: Int = 0xFFF57C00.toInt(),
    /** Shows or hides one POI of a file, or all of them (null). */
    val onPoiVisible: (GpxRepository.Entry, app.northstar.core.gpx.Waypoint?, Boolean) -> Unit = { _, _, _ -> },
    /** Gives a POI (old) the name and symbol of another (new). */
    val onChangePoi: (GpxRepository.Entry, app.northstar.core.gpx.Waypoint, app.northstar.core.gpx.Waypoint) -> Unit = { _, _, _ -> },
    val onDeletePoi: (GpxRepository.Entry, app.northstar.core.gpx.Waypoint) -> Unit = { _, _ -> },
    /** Address of a POI and what stands there, read from the installed maps (ⓘ of a POI). */
    val onPoiInfo: suspend (app.northstar.core.gpx.Waypoint) -> PoiFacts = { PoiFacts(null, null) },
    /** Finished ride recordings, listed at the bottom; [onAddRecording] takes one into the track list. */
    val recordings: List<RecordingItem> = emptyList(),
    val onAddRecording: (java.io.File) -> Unit = {},
    /** Gives a recording a new name. */
    val onRenameRecording: (java.io.File, String) -> Unit = { _, _ -> },
)

/** A finished ride recording on the GPX page. */
class RecordingItem(val file: java.io.File, val title: String, val lengthM: Double?, val dateMs: Long)

/** The synced folder on the GPX page: [label] null = none chosen yet; [status] = what the last sync did, [problem] = it didn't (fully) work. */
class SyncFolderUi(val label: String?, val status: String?, val problem: Boolean, val busy: Boolean, val onChoose: () -> Unit, val onSync: () -> Unit)

/**
 * The menu: the GPX page (tracks and POIs) or the settings page with its sub-pages (maps & terrain, map download,
 * modules, about). Large touch targets (gloves).
 * Portrait: a sheet from the bottom. Landscape (bike mount): a panel on the left – the map stays visible.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuSheet(
    page: MenuPage,
    onPage: (MenuPage) -> Unit,
    onDismiss: () -> Unit,
    entries: List<GpxRepository.Entry>,
    hidden: Set<String>,
    activeKey: String?,
    tracks: TrackActions,
    maps: List<MapStorage.MapEntry>,
    onAddMaps: () -> Unit,
    onRemoveMap: (MapStorage.MapEntry) -> Unit,
    settings: Settings,
    onReload: () -> Unit,
    onPickDem: () -> Unit,
    downloads: DownloadUi,
    modules: ModulesUi,
    /** Section the settings page opens at (from a gear); [onSettings] opens it there. */
    section: SettingsSection? = null,
    onSettings: (SettingsSection?) -> Unit = { onPage(MenuPage.SETTINGS) },
    /** Opens the map theme picker. */
    onTheme: () -> Unit = {},
) {
    val context = LocalContext.current
    val hasCompass = remember { context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null }
    // Back: a top page closes the menu, a sub-page returns to its place on the settings page
    val back = { p: MenuPage ->
        when (p) {
            MenuPage.TRACKS, MenuPage.SETTINGS -> onDismiss()
            MenuPage.MAPS, MenuPage.DOWNLOAD -> onSettings(SettingsSection.MAP)
            MenuPage.MODULES -> onSettings(SettingsSection.SYSTEM)
            MenuPage.ABOUT -> onSettings(null) // its ⓘ is on every settings page: back to the one it was opened from
            MenuPage.MODULE -> onPage(MenuPage.MODULES)
        }
    }

    val pages: @Composable () -> Unit = {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val dir = if (targetState.depth >= initialState.depth) 1 else -1
                (slideInHorizontally(tween(240)) { dir * it / 4 } + fadeIn(tween(240))) togetherWith
                    (slideOutHorizontally(tween(200)) { -dir * it / 4 } + fadeOut(tween(160)))
            },
            label = "menuPage",
        ) { p ->
            val up = { back(p) }
            Column(Modifier.fillMaxWidth()) {
                when (p) {
                    MenuPage.TRACKS -> TracksPage(entries, hidden, activeKey, tracks, up, onSettings)
                    MenuPage.SETTINGS -> SettingsPage(settings, hasCompass, section, modules, onReload, onTheme, onPage, up, onSettings)
                    MenuPage.MAPS -> MapsPage(maps, onAddMaps, onRemoveMap, settings, onReload, onPickDem, downloads, { onPage(MenuPage.DOWNLOAD) }, up)
                    MenuPage.DOWNLOAD -> DownloadPage(downloads, up)
                    MenuPage.MODULES -> ModulesPage(modules, settings, up) { id ->
                        // Remote, group ride and US public lands live in settings sections instead of a page
                        when (id) {
                            REMOTE_MODULE -> onSettings(SettingsSection.REMOTE)
                            CAMERA_MODULE -> onSettings(SettingsSection.CAMERA)
                            PHONE_MODULE -> onSettings(SettingsSection.PHONE)
                            GROUP_MODULE -> onSettings(SettingsSection.LORA)
                            PUBLIC_LANDS_MODULE, OVERLAYS_MODULE -> onSettings(SettingsSection.MAP)
                            else -> { modules.onOpen(id); onPage(MenuPage.MODULE) }
                        }
                    }
                    MenuPage.MODULE -> ModulePage(modules, up)
                    MenuPage.ABOUT -> AboutPage(modules, up)
                }
            }
        }
    }

    // Colors: the "Northstar Night" theme around it (NavigationScreen: accent color, high contrast)
    val window = LocalWindowInfo.current.containerSize
    if (window.width > window.height) {
        // Landscape: panel on the left; Back goes up one page, on a top page it closes the menu
        BackHandler { back(page) }
        val screenDp = with(LocalDensity.current) { window.width.toDp() }
        // GPX: a panel beside the map; settings and their sub-pages take the whole width (more room, nothing beside them is needed)
        val target = if (page == MenuPage.TRACKS) (screenDp * 0.64f).coerceIn(420.dp, 680.dp).coerceAtMost(screenDp) else screenDp
        val width by androidx.compose.animation.core.animateDpAsState(target, tween(240), label = "menuWidth")
        SidePanel(width, page, onDismiss) { pages() }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline) },
        ) {
            HideSystemBarsInSheet()
            // Back on a sub-page returns to the page above instead of closing the menu
            BackHandler(enabled = page.depth > 0) { back(page) }
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) { pages() }
        }
    }
}

/** The menu's pages have changed places after this long (their slide takes 240 ms). */
private const val PAGE_CHANGE_MS = 300L

/** Landscape menu: full height on the left, the map stays visible on the right (a tap there closes the menu). */
@Composable
private fun SidePanel(width: Dp, page: MenuPage, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    // Slides in when it is opened. A screen that was recreated with the menu open (map downloaded, map size …) shows it
    // at once: sliding in again let the dashboard flash up
    var wasOpen by rememberSaveable { mutableStateOf(false) }
    val shown = remember { MutableTransitionState(wasOpen) }.apply { targetState = true }
    LaunchedEffect(Unit) { wasOpen = true }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(shown, enter = fadeIn(tween(200))) {
            Box(
                // A tap, not a clickable: the dimmed area must not take the focus of a remote control's menu mode
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
                    .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
            )
        }
        AnimatedVisibility(shown, enter = slideInHorizontally(tween(240)) { -it }) {
            Surface(
                Modifier.fillMaxHeight().width(width),
                shape = RoundedCornerShape(topEnd = 30.dp, bottomEnd = 30.dp),
                color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                // Remote control menu mode: the focus frame moves into the panel when it opens (no effect on touch)
                val frame = LocalRemoteFrame.current
                DisposableEffect(Unit) { frame.menuShown = true; onDispose { frame.menuShown = false } }
                // Only without touch: in touch mode a text field is all that can take the focus – after a map download
                // (the screen reloads on the download page) the keyboard covered the page until Back was pressed
                val inputMode = LocalInputModeManager.current
                var first by remember { mutableStateOf(true) }
                LaunchedEffect(page) {
                    if (!first) delay(PAGE_CHANGE_MS) // the page left takes its framed button along: wait until it is gone
                    first = false
                    if (inputMode.inputMode != InputMode.Touch) frame.show()
                }
                Column(
                    Modifier.fillMaxSize().focusRequester(frame.menu.start).frameArea(frame, frame.menu)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
                ) { content() }
            }
        }
    }
}

/** Name of a track as shown: a file with one track goes by the file's title, otherwise by the track's own name. */
internal fun displayName(entry: GpxRepository.Entry, index: Int) =
    if (entry.gpx.tracks.size == 1) entry.title else entry.gpx.tracks[index].name

/** A menu entry as a row (e.g. "Download maps"). */
@Composable
private fun MenuItem(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconSquare(icon)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(NorthstarIcons.Open, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- maps & terrain

@Composable
private fun MapsPage(
    maps: List<MapStorage.MapEntry>,
    onAddMaps: () -> Unit,
    onRemoveMap: (MapStorage.MapEntry) -> Unit,
    settings: Settings,
    onReload: () -> Unit,
    onPickDem: () -> Unit,
    downloads: DownloadUi,
    onDownloadPage: () -> Unit,
    onBack: () -> Unit,
) {
    PageHeader("Maps & terrain", onBack) {
        Button(onClick = onAddMaps) {
            Icon(NorthstarIcons.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Add map")
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MenuItem(NorthstarIcons.Map, "Download maps", "OpenAndroMaps regions · updates") { onDownloadPage() }
        JobsCard(downloads)
        Card {
            maps.forEachIndexed { i, map ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                MapRow(map, onRemoveMap) { TerrainAction(map, downloads) }
            }
        }
        Hint("Several maps are shown together. Their routing files and elevation data are listed below.")
        // The world map is fetched on the download page; here only while one is installed (to see or remove it)
        if (downloads.overview != null) OverviewMapCard(downloads)
        downloads.companion?.let { CompanionSection(maps, it, downloads) }
        TerrainSection(maps, settings, downloads, onReload, onPickDem)
    }
}

@Composable
private fun MapRow(map: MapStorage.MapEntry, onRemove: (MapStorage.MapEntry) -> Unit, extra: @Composable () -> Unit = {}) {
    var confirm by remember(map.id) { mutableStateOf(false) }
    val frame = rememberQuestionFrame(confirm) { confirm = false }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(NorthstarIcons.Map, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                mapTitle(map),
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(String.format(Locale.US, "%.1f GB", map.sizeBytes / 1e9), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (confirm) {
            TextButton(onClick = { confirm = false }, modifier = Modifier.focusRequester(frame.no)) { Text("Cancel") }
            DangerButton("Remove") { onRemove(map) }
        } else {
            extra()
            IconButton(onClick = { confirm = true }, modifier = Modifier.focusRequester(frame.asked)) { Icon(NorthstarIcons.Delete, "Remove map", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// ---------------------------------------------------------------- about

@Composable
private fun AboutPage(modules: ModulesUi, onBack: () -> Unit) {
    PageHeader("About", onBack)
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.northstar_logo), "Northstar logo", Modifier.height(88.dp))
                    Column(Modifier.padding(start = 18.dp)) {
                        Text("Northstar", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "Off-road motorcycle navigation with offline maps and GPX tracks. Free software (GPL-3.0).",
                    style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp),
                )
                AboutText(
                    "Licensed under the GNU General Public License v3.0 (gnu.org/licenses/gpl-3.0). Third-party notices: " +
                        "THIRD_PARTY.md in the source code (Mapsforge, Elevate, OpenAndroMaps, Inter, BRouter, GraphHopper …).",
                )
                AboutText(
                    "Based on \"Ivan, the navigator\" (ivan-navigator), $ORIGINAL_REPO – the original copyright and license " +
                        "notices are kept. Modified by Northstar, 2026.",
                )
            }
        }
        Card {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Maps", style = MaterialTheme.typography.titleSmall)
                AboutText(
                    "Maps by OpenAndroMaps – free, made by volunteers and financed by donations. If you ride with them, " +
                        "please support the project: openandromaps.org/en/donate",
                )
                AboutText(
                    "Maps by OpenAndroMaps: CC BY-NC-ND 4.0 (creativecommons.org/licenses/by-nc-nd/4.0), " +
                        "openandromaps.org/en/license. Map data © OpenStreetMap contributors (ODbL).",
                )
                AboutText(
                    "Overview maps (raster, low zoom levels) by OpenAndroMaps / Michael Bechtold (CC BY-SA), " +
                        "openandromaps.org/downloads/ubersichts-karten. Contains Natural Earth (public domain), OpenTopoMap " +
                        "(CC BY-SA), OpenStreetMap (openstreetmap.de), GIScience Heidelberg hillshade/roads, GEBCO bathymetry.",
                )
                AboutText(
                    "Uses Elevate map theme by Tobias Kühn, openandromaps.org/en/legend/elevate-mountain-hike-theme – " +
                        "included unmodified and complete. Licenses: CC BY-NC-SA 4.0 (non-commercial), CC BY-ND 4.0 " +
                        "(commercial, unmodified): openandromaps.org/wp-content/users/tobias/licenses.txt",
                )
            }
        }
        Card {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Routing", style = MaterialTheme.typography.titleSmall)
                AboutText(
                    "Offline routing: BRouter (brouter.de), built in, with its routing files from brouter.de. MIT License, " +
                        "© BRouter contributors. Northstar's motorcycle profiles contain parts of BRouter's car-vario profile (MIT).",
                )
                AboutText(
                    "Online routing and address search: powered by GraphHopper API (graphhopper.com), with your own API key " +
                        "and under GraphHopper's terms (the free plan is for non-commercial use).",
                )
                AboutText("Routing data © OpenStreetMap contributors (ODbL), openstreetmap.org/copyright.")
            }
        }
        Card {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("US public lands", style = MaterialTheme.typography.titleSmall)
                AboutText(
                    "Motor Vehicle Use Map: U.S. Forest Service (apps.fs.usda.gov). Surface Management Agency: Bureau of Land " +
                        "Management (gis.blm.gov). U.S. government works, public domain; downloaded only when you ask for it.",
                )
            }
        }
        ModuleCreditCards(modules)
        Card {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Other components", style = MaterialTheme.typography.titleSmall)
                AboutText(
                    "Map engine Mapsforge (LGPL-3.0) · Font Inter (SIL Open Font License 1.1) · Elevation data: " +
                        "Mapzen Terrain Tiles on AWS (SRTM, EU-DEM, GMTED and others)",
                )
                AboutText("US elevation data (optional): USGS 3D Elevation Program (3DEP), U.S. Geological Survey – public domain.")
            }
        }
    }
}

/** Original project this app is based on (GPL-3.0 §5a: modified work, origin named). */
private const val ORIGINAL_REPO = "github.com/dbuelow/ivan-navigator"

@Composable
private fun AboutText(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

// ---------------------------------------------------------------- modules

@Composable
private fun ModulesPage(ui: ModulesUi, settings: Settings, onBack: () -> Unit, onOpen: (String) -> Unit) {
    var confirm by remember { mutableStateOf<Pair<NorthstarModule, String>?>(null) }
    PageHeader("Functions", onBack)
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Built-in riding aids first (settings), then the modules
        RidingAidsCard(settings)
        // The modules with a place of their own in the settings (RAIL_MODULES) are switched on and set up there, not here
        val (debug, features) = ui.listed.partition { it.debug }
        for (m in features) ModuleCard(m, ui, onOpen) { confirm = it }
        Hint("Handlebar remote, cameras, iPhone messages, LoRa group ride, US public lands and UK byways have their own settings: Remote, Camera, iPhone, LoRa and Map.")
        if (debug.isNotEmpty()) {
            SectionTitle("Debug")
            for (m in debug) ModuleCard(m, ui, onOpen) { confirm = it }
        }
    }
    confirm?.let { (m, text) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Switch off “${m.title}”?") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { confirm = null; ui.onToggle(m, false) }) { Text("Switch off") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/** One module: its switch and, while on, the way to its page. [onConfirm]: ask before switching off. */
@Composable
private fun ModuleCard(m: NorthstarModule, ui: ModulesUi, onOpen: (String) -> Unit, onConfirm: (Pair<NorthstarModule, String>) -> Unit) {
    val on = m in ui.enabled
    // What the module still needs (e.g. an Android permission): offered right after switching on, then shown in red
    val attention = rememberAttention(m, on)
    var justOn by remember { mutableStateOf(false) }
    if (justOn && on) {
        val a = runCatching { m.attention() }.getOrNull()
        if (a != null) ModuleAttentionDialog(m, a) { justOn = false } else justOn = false
    }
    Card {
        ToggleRow(m.title, m.description, on) { want ->
            val warning = if (!want) m.disableWarning() else null
            if (warning != null) onConfirm(m to warning) else { ui.onToggle(m, want); justOn = want }
        }
        if (on && attention != null) { Divider(); ModuleAttentionRow(attention) }
        if (on) {
            Divider()
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(m.id) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(m.icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text("${m.title}: settings", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 12.dp))
                Icon(NorthstarIcons.Chevron, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ModulePage(ui: ModulesUi, onBack: () -> Unit) {
    val m = ui.all.firstOrNull { it.id == ui.openId }
    PageHeader(m?.title ?: "Functions", onBack)
    if (m == null) return
    // Switched off (e.g. opened from a routing button): its switch; once on, its page
    if (m !in ui.enabled) { Card { ToggleRow(m.title, m.description, false) { ui.onToggle(m, it) } }; return }
    m.Page(ui.host)
}

// ---------------------------------------------------------------- building blocks

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Segments(title: String, options: List<T>, selected: T, label: (T) -> String, note: String? = null, onSelect: (T) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        // Raised buttons side by side, the chosen one pressed in (like the dashboard buttons)
        ChoiceChips(options.map(label), { options[it] == selected }) { i -> options[i].let { if (it != selected) onSelect(it) } }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
    }
}

internal fun percent(f: Float) = "${(f * 100).roundToInt()} %"

internal fun nightLabel(m: NightMode) = when (m) {
    NightMode.OFF -> "Off"
    NightMode.ON -> "On"
    NightMode.AUTO -> "Auto"
}

internal fun plural(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"
