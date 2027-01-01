package app.northstar.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.northstar.core.gpx.PoiKind
import app.northstar.core.search.MapPoiCategory
import app.northstar.core.UnitFormat
import app.northstar.core.units
import app.northstar.fuel.FuelTrip
import app.northstar.map.ThemeSymbols
import app.northstar.module.NorthstarModule
import androidx.compose.runtime.key
import app.northstar.map.PoiIcons
import app.northstar.settings.NightMode
import app.northstar.core.obd.CoolantWarning
import app.northstar.settings.Settings
import app.northstar.ui.UiStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Sections of the settings page; the gears on the dashboard and on the GPX page jump to one of them. */
enum class SettingsSection(val title: String) {
    DASHBOARD("Dashboard"), MAP("Map"), TRACKS("Tracks"), POIS("POIs"), GPS("GPS"), FUEL("Fuel"), OBD("OBD2"), REMOTE("Remote"), CAMERA("Camera"), PHONE("iPhone"), LORA("LoRa"), UNITS("Units"), SYSTEM("System"),
}

/**
 * Settings: categories in a rail on the left ([SettingsRail], only icons when narrow), the chosen category's cards
 * on the right. Opened at [section] (e.g. from a gear on the dashboard): its category, scrolled there. Maps,
 * downloads, modules and "About" are sub-pages reached from here ([onPage]); ⓘ at the top right opens "About".
 */
@Composable
internal fun SettingsPage(
    s: Settings,
    hasCompass: Boolean,
    section: SettingsSection?,
    modules: ModulesUi,
    onReload: () -> Unit,
    onTheme: () -> Unit,
    onPage: (MenuPage) -> Unit,
    onBack: () -> Unit,
    /** Sets the section the page opens at; a tap in the rail clears it (else turning the screen went back to it). */
    onSection: (SettingsSection?) -> Unit = {},
) {
    PageHeader("Settings", onBack) { RoundButton(NorthstarIcons.Info, "About Northstar") { onPage(MenuPage.ABOUT) } }
    val compact = settingsRailCompact()
    // Saveable: turning the screen recreates the activity with the same [section]; the category chosen since stays
    var category by rememberSaveable(section) { mutableStateOf(section?.category ?: lastSettingsCategory) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp)) {
        // The menu sheet loses its saved state when the screen turns: the gear's section must not win again
        SettingsRail(category, compact) { lastSettingsCategory = it; category = it; onSection(null) }
        // One category at a time: it starts at the top, or at the section a gear asked for
        key(category) {
            lastSettingsCategory = category
            val scroll = rememberScrollState()
            val tops = remember { mutableStateMapOf<SettingsSection, Int>() }
            val target = section?.takeIf { it.category == category && it != category.sections.first() }
            LaunchedEffect(target, target?.let { tops[it] }) { target?.let { tops[it] }?.let { scroll.animateScrollTo(it) } }
            Column(Modifier.weight(1f).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(category.heading, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
                SettingsContent(s, hasCompass, category, compact, modules, tops, onReload, onTheme, onPage)
                Spacer(Modifier.height(if (target != null) 360.dp else 24.dp)) // room so a section further down can scroll to the top
            }
        }
    }
}

/** The sections of one [category]; [tops] collects where each starts (to scroll to it). */
@Composable
private fun SettingsContent(
    s: Settings,
    hasCompass: Boolean,
    category: SettingsCategory,
    compact: Boolean,
    modules: ModulesUi,
    tops: MutableMap<SettingsSection, Int>,
    onReload: () -> Unit,
    onTheme: () -> Unit,
    onPage: (MenuPage) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        @Composable
        fun Section(sec: SettingsSection, content: @Composable () -> Unit) {
            if (sec.category != category) return
            Column(
                Modifier.onGloballyPositioned { tops[sec] = it.positionInParent().y.roundToInt() },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // A category of several sections names each (GPS & Fuel, Units & System)
                if (category.sections.size > 1) SectionTitle(sec.title)
                content()
            }
        }

        Section(SettingsSection.DASHBOARD) {
            ToggleGrid(
                { m -> ToggleTile(NorthstarIcons.Cockpit, "Dashboard", if (s.dashboard) "Map, speed and fuel panels" else "Map alone – in landscape tap it for its buttons", s.dashboard, m) { s.dashboard = it } },
                { m -> ToggleTile(NorthstarIcons.Clock, "Status bar", "Bar at the very top: clock, battery, altitude", s.showStatusLine, m) { s.showStatusLine = it } },
                { m -> ToggleTile(NorthstarIcons.Apps, "Apps dashboard", "\"Home\" toggles to favorite apps and a widget", s.appsDashboard, m, enabled = s.dashboard) { s.appsDashboard = it } },
            )
            Card {
                Segments(
                    "Screen orientation", app.northstar.settings.ScreenOrientation.entries, s.orientation, { it.label },
                    note = if (app.northstar.settings.deviceIgnoresOrientation) "This device doesn't let the app turn the screen. To turn it: switch on auto-rotate on the device, hold it the new way, then switch auto-rotate off again – so it doesn't turn on the bike."
                        else "Landscape or Portrait holds the screen – on the bike it doesn't turn by itself",
                ) { s.orientation = it }
                // Device mounted the other way round: turn the screen by 180° (pressed in while on) – not where it has no effect
                if (s.orientation != app.northstar.settings.ScreenOrientation.AUTO && !app.northstar.settings.deviceIgnoresOrientation) {
                    RaisedChip(
                        if (s.orientationFlipped) "Turned by 180° · tap to turn back" else "Turn by 180°", s.orientationFlipped,
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).fillMaxWidth(),
                    ) { s.orientationFlipped = !s.orientationFlipped }
                }
                Spacer(Modifier.size(6.dp))
            }
        }

        Section(SettingsSection.MAP) {
            var choosingPois by remember { mutableStateOf(false) }
            if (choosingPois) app.northstar.screen.PoiCategoriesDialog(s, onReload) { choosingPois = false }
            SectionTitle("Map type & theme")
            Card { ThemeChoice(s, compact, onReload, onTheme) }
            TileGrid(listOf(0, 1), columns = if (compact) 1 else 2) { i, m ->
                if (i == 0) LinkTile(NorthstarIcons.Map, "Download maps", "OpenAndroMaps regions · updates", m) { onPage(MenuPage.DOWNLOAD) }
                else LinkTile(NorthstarIcons.Terrain, "Installed maps & terrain", "Maps, hillshading, elevation data", m) { onPage(MenuPage.MAPS) }
            }
            SectionTitle("Map display")
            Card {
                Segments("Map size", listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f), s.mapScale, ::percent, note = "Enlarges the whole map: roads, symbols, names and tracks") { s.mapScale = it; onReload() }
                Segments("Label size", listOf(0.85f, 1.0f, 1.2f, 1.4f), s.labelScale, ::percent, note = "Only the names on the map, on top of the map size") { s.labelScale = it; onReload() }
                Segments(
                    "Crosshair off after", listOf(0, 10, 30, 60), s.crosshairSeconds, { if (it == 0) "Off" else "$it s" },
                    note = "Map moved by hand: without further operation it jumps back to your position. A track or POI you had shown stays while you stand · Off: only with the position button",
                ) { s.crosshairSeconds = it }
                Segments("Night mode", NightMode.entries, s.nightMode, ::nightLabel, note = "Auto switches at sunset and sunrise") { s.nightMode = it }
                AccentChoice(s.accent) { s.accent = it }
                Segments("Look", UiStyle.entries, s.uiStyle, { it.label }, note = "Raised: shadows and a light edge · Glass: see-through over the map") { s.uiStyle = it }
                Spacer(Modifier.size(6.dp))
            }
            ToggleGrid(
                { m -> ToggleTile(NorthstarIcons.Speed, "Speed card", "On the map, top left", s.showSpeed, m) { s.showSpeed = it } },
                { m -> ToggleTile(NorthstarIcons.Chart, "Elevation", "On the map, while following", s.elevationCard, m) { s.elevationCard = it } },
                { m -> ToggleTile(NorthstarIcons.Map, "Track overview", "Whole track, bottom left", s.overviewMap, m) { s.overviewMap = it } },
                { m -> ToggleTile(NorthstarIcons.AutoZoom, "Auto-zoom", "Close when slow, wider when fast", s.autoZoom, m) { s.autoZoom = it } },
                { m -> ToggleTile(NorthstarIcons.Contrast, "High contrast", "Stronger colors for bright sunlight", s.highContrast, m) { s.highContrast = it } },
                { m ->
                    ToggleTile(
                        NorthstarIcons.Visible, "Map POIs", "Fuel, food, lodging …", !s.hidePois, m,
                        action = { GearButton("Map POI categories") { choosingPois = true } },
                    ) { s.hidePois = !it; onReload() }
                },
            )
            PublicLandsSection(modules)
            OverlaysSection(modules)
        }

        Section(SettingsSection.TRACKS) {
            Card {
                StepSegments("Line width", listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.5f), s.trackWidth, ::percent) { s.trackWidth = it }
                StepSegments("Opacity", listOf(0.4f, 0.6f, 0.8f, 1.0f), s.trackOpacity, ::percent, note = "Lower: the map shines through the track") { s.trackOpacity = it }
                ColorRow("Color", TRACK_COLORS, s.trackColor, autoLabel = "From the GPX file, else one per file") { s.trackColor = it }
                Spacer(Modifier.size(6.dp))
            }
            ToggleTile(
                NorthstarIcons.Layers, "Track by surface", "Marks where a track leaves the asphalt", s.colorBySurface,
                Modifier.fillMaxWidth(), legend = { SurfaceLegend() },
            ) { s.colorBySurface = it }
            AheadSettings(s)
        }

        Section(SettingsSection.POIS) {
            Card {
                StepSegments(
                    "Symbol size", listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f), s.poiSize, ::percent,
                    note = "Your own POIs and those of the map (fuel, food …) · the map reloads briefly",
                ) { s.poiSize = it; onReload() }
                ColorRow("Color of your own POIs", POI_COLORS, s.poiColor, autoLabel = null) { s.poiColor = it }
                PoiPreview(s.poiColor, s.poiSize)
                MapPoiPreview(s.mapTheme, s.poiSize)
                Spacer(Modifier.size(6.dp))
            }
            Hint("Symbols follow the GPX symbol name (<sym>), e.g. the standard Garmin names “Gas Station”, “Campground”, “Restaurant”, “Lodging”, “Parking Area”, “Scenic Area”, “Drinking Water”. A color in the name (“Flag, Blue”) wins over the color above.")
        }

        Section(SettingsSection.GPS) {
            ToggleGrid(
                { m -> ToggleTile(NorthstarIcons.MyLocation, "GPS in the status bar", "Signal and accuracy, e.g. GPS ±${units.heightText(5.0)}", s.showGpsStatus, m) { s.showGpsStatus = it } },
                { m ->
                    ToggleTile(
                        NorthstarIcons.Compass, "Compass when standing", if (hasCompass) "Turns the map until you ride off" else "This device has no compass",
                        s.compassWhenStanding && hasCompass, m, enabled = hasCompass,
                    ) { s.compassWhenStanding = it }
                },
            )
        }

        Section(SettingsSection.FUEL) { FuelSettings() }

        Section(SettingsSection.OBD) { ObdSettings(s) }

        Section(SettingsSection.REMOTE) { RemoteSection(modules) }

        Section(SettingsSection.CAMERA) { CameraSection(modules) }

        Section(SettingsSection.PHONE) { PhoneSection(modules) }

        Section(SettingsSection.LORA) { LoraSection(modules) }

        Section(SettingsSection.UNITS) { UnitChoice(s, onReload) }

        Section(SettingsSection.SYSTEM) {
            // Switched-on modules show their own card here (e.g. the recording with its Start/Stop)
            for (m in modules.enabled) key(m.id) { m.MenuCard(modules.host) }
            ModulesTile(modules, functionsSummary(ridingAids(s), modules.listed.count { it in modules.enabled }, modules.listed.size)) { onPage(MenuPage.MODULES) }
            BackupRows()
            CrashReportRow()
            TripHistoryRow()
            LinkRow(NorthstarIcons.Info, "About Northstar", "Version, licenses, map attribution") { onPage(MenuPage.ABOUT) }
        }
    }
}

private val POI_COLORS = listOf(
    0xFFFF6D00.toInt(), 0xFFD50000.toInt(), 0xFF2962FF.toInt(), 0xFF00C853.toInt(),
    0xFFD500F9.toInt(), 0xFF6D4C41.toInt(), 0xFF212121.toInt(),
)

@Composable
private fun FuelSettings() {
    val trip by FuelTrip.state.collectAsState()
    var asking by remember { mutableStateOf(false) }
    if (asking) app.northstar.screen.FilledUpDialog { asking = false }
    Card {
        if (units.gallons) {
            // Stored in liters: steps of 0.1 gal and 1 mpg, snapped so the shown number moves by exactly one step
            val gal = (trip.tankL / UnitFormat.GALLON_L * 10).roundToInt()
            val mpg = UnitFormat.mpg(trip.litersPer100Km).roundToInt()
            StepRow("Tank size", units.volume(trip.tankL, 1), { FuelTrip.setTank((gal - 1) / 10.0 * UnitFormat.GALLON_L) }, { FuelTrip.setTank((gal + 1) / 10.0 * UnitFormat.GALLON_L) })
            StepRow(
                "Consumption", units.consumption(trip.litersPer100Km),
                { FuelTrip.setConsumption(UnitFormat.litersPer100Km((mpg - 1).coerceAtLeast(1).toDouble())) },
                { FuelTrip.setConsumption(UnitFormat.litersPer100Km((mpg + 1).toDouble())) },
            )
        } else {
            // Snapped as well: values set in gallons are not whole liters
            val liters = trip.tankL.roundToInt()
            val tenths = (trip.litersPer100Km * 10).roundToInt()
            StepRow("Tank size", "$liters L", { FuelTrip.setTank(liters - 1.0) }, { FuelTrip.setTank(liters + 1.0) })
            StepRow(
                "Consumption", units.consumption(trip.litersPer100Km),
                { FuelTrip.setConsumption((tenths - 1) / 10.0) }, { FuelTrip.setConsumption((tenths + 1) / 10.0) },
            )
        }
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Since fill-up ${units.distance(trip.sinceRefuelKm * 1000, 1)} · today ${units.distance(trip.todayKm * 1000, 1)}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { asking = true }) { Text("Filled up") }
        }
    }
    Hint("Fuel left and range on the dashboard are estimated from these values and the distance ridden since the last fill-up.")
}

/** Settings to a file (e.g. the Northstar folder) and back – for updates without a store. */
@Composable
private fun BackupRows() {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun toast(t: String) = android.widget.Toast.makeText(context, t, android.widget.Toast.LENGTH_LONG).show()
    val save = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching { app.northstar.settings.SettingsBackup.save(context, uri) }
            .onSuccess { toast("Settings saved") }.onFailure { toast("Not saved: ${it.message?.take(60)}") }
    }
    val load = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { app.northstar.settings.SettingsBackup.load(context, uri) }
            .onSuccess { toast("$it settings loaded – Northstar restarts"); app.northstar.settings.SettingsBackup.restart(context) }
            .onFailure { toast("Not loaded: ${it.message?.take(60)}") }
    }
    LinkRow(NorthstarIcons.Settings, "Save settings", "To a file, e.g. in the Northstar folder (incl. API key)") { save.launch(app.northstar.settings.SettingsBackup.FILE_NAME) }
    LinkRow(NorthstarIcons.Settings, "Load settings", "After a reinstall: read the saved file, then restart") { load.launch(arrayOf("application/json", "*/*")) }
}

/** Why a trip is back at 0. */
@Composable
private fun TripHistoryRow() {
    var open by rememberSaveable { mutableStateOf(false) }
    LinkRow(NorthstarIcons.Log, "Trip history", "When Trip 1 and Trip 2 were reset, and their values at each start") { open = true }
    if (open) TripLogDialog { open = false }
}

/** Only there after a crash. */
@Composable
private fun CrashReportRow() {
    val report by app.northstar.crash.CrashLog.report.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    if (report != null) LinkRow(NorthstarIcons.Log, "Crash report", "Northstar crashed: read, share or delete the report") { open = true }
    if (open) app.northstar.crash.CrashDialog { open = false }
}

@Composable
private fun ObdSettings(s: Settings) {
    fun set(rpm: Int) { s.maxRpm = rpm.coerceIn(Settings.MAX_RPM_RANGE) }
    val obd by app.northstar.obd.ObdHub.state.collectAsState()
    var picking by remember { mutableStateOf(false) }
    if (picking) app.northstar.obd.ObdPickerDialog(s) { picking = false }
    Card {
        ToggleRow("OBD2 adapter", "Classic Bluetooth (ELM327): rpm, coolant temperature, battery voltage", s.obdEnabled) { s.useObd(it) }
        val status = when {
            !s.obdEnabled -> "Off"
            obd.link == app.northstar.obd.ObdLink.CONNECTED -> "Connected: ${obd.device}"
            else -> "Searching …"
        }
        // A row of the card, not a tile (a tile inside the card drew a second frame on its edge)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Choose adapter") { picking = true }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Adapter: ${s.obdName ?: "automatic"}", style = MaterialTheme.typography.titleMedium)
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(NorthstarIcons.Open, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Divider()
        ToggleRow("WunderLINQ (BMW)", "Instead of the adapter: rpm, engine temperature, voltage and range from the WunderLINQ app on this device", s.wunderLinqData) { s.useWunderLinq(it) }
        if (s.wunderLinqData) Text(
            if (obd.link == app.northstar.obd.ObdLink.CONNECTED) "Receiving values from the WunderLINQ app."
            else "No values yet. Ignition on, WunderLINQ app opened once and connected?",
            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
        )
        Divider()
        // Numbers only on the buttons (six in a row), the unit in the title
        fun degrees(c: Int) = units.temperature(c).split(' ')
        Segments(
            "Coolant warning (${degrees(CoolantWarning.DEFAULT_C)[1]})", CoolantWarning.CHOICES_C, s.coolantWarnC,
            { if (it == CoolantWarning.OFF) "Off" else degrees(it)[0] },
            note = "From here on the coolant is red and blinks on the dashboard",
        ) { s.coolantWarnC = it }
        StepRow("Max RPM", "${s.maxRpm} rpm", { set(s.maxRpm - Settings.MAX_RPM_STEP) }, { set(s.maxRpm + Settings.MAX_RPM_STEP) })
        Spacer(Modifier.size(8.dp))
    }
    Hint("Full scale of the rev bar on the dashboard; the last fifth is red. Set it to your engine's rev limit.")
}

/** Size of [RoundButton]. */
private val STEP_BUTTON = 52.dp

@Composable
private fun StepRow(title: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val density = LocalDensity.current
    val valueWidth = 130.dp * density.fontScale.coerceIn(1f, 1.3f)
    val measurer = rememberTextMeasurer()
    @Composable
    fun Buttons(modifier: Modifier) {
        RoundButton(NorthstarIcons.Remove, "Less", onMinus)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = modifier.padding(horizontal = 4.dp))
        RoundButton(NorthstarIcons.Add, "More", onPlus)
    }
    BoxWithConstraints(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp)) {
        val name = with(density) { measurer.measure(title, MaterialTheme.typography.titleMedium, softWrap = false, maxLines = 1).size.width.toDp() }
        if (name + 8.dp + valueWidth + STEP_BUTTON * 2 <= maxWidth) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Buttons(Modifier.width(valueWidth))
        } else Column {
            // Phone or large system font: the name above its buttons, not squeezed beside them
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Buttons(Modifier.weight(1f)) }
        }
    }
}

/** The map's own POIs (fuel, food …) as its theme draws them: their colors belong to the theme, only the size can be set. */
@Composable
private fun MapPoiPreview(theme: String?, scale: Float) {
    val context = LocalContext.current
    val px = (64 * scale).roundToInt()
    val symbols by produceState<Map<MapPoiCategory, ImageBitmap>>(emptyMap(), theme, px) {
        value = withContext(Dispatchers.IO) { ThemeSymbols.load(context, theme, px).mapValues { it.value.asImageBitmap() } }
    }
    if (symbols.isEmpty()) return
    Text("POIs of the map · colors of the map theme", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (c in MapPoiCategory.entries) symbols[c]?.let { bmp ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MapSymbol(bmp, (28 * scale).dp)
                Text(c.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A symbol of the map theme on a light ground like the map's (they are made for it). */
@Composable
internal fun MapSymbol(bitmap: ImageBitmap, size: Dp) {
    Box(Modifier.size(size + 8.dp).background(Color(0xFFF1F3EC), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        Image(bitmap, null, Modifier.size(size))
    }
}

/** The own POI symbols as they look on the map with the chosen color and size. */
@Composable
private fun PoiPreview(color: Int, scale: Float) {
    val px = (64 * scale).roundToInt()
    // Drawn in the background: rendering every symbol on the main thread held up opening the settings
    val bitmaps by produceState<Map<PoiKind, ImageBitmap>>(emptyMap(), color, px) {
        value = withContext(Dispatchers.Default) { val icons = PoiIcons(); PoiKind.entries.associateWith { icons.androidBitmap(it, color, px).asImageBitmap() } }
    }
    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (k in PoiKind.entries) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val bmp = bitmaps[k]
                if (bmp != null) Image(bmp, k.name, Modifier.size((28 * scale).dp)) else Spacer(Modifier.size((28 * scale).dp))
                Text(k.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconSquare(icon)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(NorthstarIcons.Open, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** [LinkRow] as a tile of a grid (two side by side when wide). */
@Composable
private fun LinkTile(icon: ImageVector, title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    Tile(modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconSquare(icon)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(NorthstarIcons.Open, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Functions" across the full width; switched-on modules show their marker (e.g. "● REC"). */
@Composable
internal fun ModulesTile(modules: ModulesUi, summary: String, onClick: () -> Unit) {
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconSquare(NorthstarIcons.Module)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Functions", style = MaterialTheme.typography.titleMedium)
                // Counts what the page lists (the rail modules are in their own settings)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            for (m in modules.enabled) if (m in modules.listed) key(m.id) { ModuleChip(m) }
            Icon(NorthstarIcons.Open, null, Modifier.padding(start = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ModuleChip(m: NorthstarModule) {
    val chip by m.statusChip.collectAsState()
    chip?.let { c ->
        Text(
            c.text, color = c.color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 6.dp).background(c.color.copy(alpha = 0.16f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
