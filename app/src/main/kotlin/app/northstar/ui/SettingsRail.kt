package app.northstar.ui

import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.northstar.map.MapTheme
import app.northstar.map.ThemeId
import app.northstar.settings.Settings
import kotlin.math.abs

/**
 * The categories in the rail on the left of the settings page; each shows one or more [SettingsSection]s. A gear
 * elsewhere (dashboard, GPX page) still names a section: the page opens its category and scrolls to it.
 */
internal enum class SettingsCategory(val title: String, val heading: String) {
    DASHBOARD("Dashboard", "Dashboard & screen"),
    MAP("Map", "Map & overlays"),
    TRACKS("Tracks", "Tracks"),
    POIS("POIs", "POIs"),
    GPS_FUEL("GPS & Fuel", "GPS & fuel"),
    OBD("OBD2", "OBD2 engine"),
    REMOTE("Remote", "Handlebar remote"),
    CAMERA("Camera", "Cameras"),
    PHONE("iPhone", "iPhone messages"),
    LORA("LoRa", "LoRa group ride"),
    SYSTEM("System", "Units & system");

    val icon: ImageVector get() = when (this) {
        DASHBOARD -> NorthstarIcons.Cockpit
        MAP -> NorthstarIcons.Layers
        TRACKS -> NorthstarIcons.Route
        POIS -> NorthstarIcons.Flag
        GPS_FUEL -> NorthstarIcons.Fuel
        OBD -> NorthstarIcons.Engine
        REMOTE -> NorthstarIcons.Remote
        CAMERA -> NorthstarIcons.Camera
        PHONE -> NorthstarIcons.Message
        LORA -> NorthstarIcons.Group
        SYSTEM -> NorthstarIcons.Settings
    }

    val sections: List<SettingsSection> get() = SettingsSection.entries.filter { it.category == this }
}

internal val SettingsSection.category: SettingsCategory
    get() = when (this) {
        SettingsSection.DASHBOARD -> SettingsCategory.DASHBOARD
        SettingsSection.MAP -> SettingsCategory.MAP
        SettingsSection.TRACKS -> SettingsCategory.TRACKS
        SettingsSection.POIS -> SettingsCategory.POIS
        SettingsSection.GPS, SettingsSection.FUEL -> SettingsCategory.GPS_FUEL
        SettingsSection.OBD -> SettingsCategory.OBD
        SettingsSection.REMOTE -> SettingsCategory.REMOTE
        SettingsSection.CAMERA -> SettingsCategory.CAMERA
        SettingsSection.PHONE -> SettingsCategory.PHONE
        SettingsSection.LORA -> SettingsCategory.LORA
        SettingsSection.UNITS, SettingsSection.SYSTEM -> SettingsCategory.SYSTEM
    }

/** Category shown when the settings open without a section (the last one chosen while the app runs). */
internal var lastSettingsCategory = SettingsCategory.DASHBOARD

/** Narrow screens (portrait, phones): the rail shows only icons. */
@Composable
internal fun settingsRailCompact(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } < 700.dp

/** Width of the rail: icon and a short name on the 7" landscape screen (about a sixth), only icons when narrow. */
internal fun settingsRailWidth(compact: Boolean): Dp = if (compact) 64.dp else 164.dp

/**
 * The categories one below the other; the chosen one pressed in and in the accent color (like [RaisedChip]). Opens
 * scrolled so the chosen one is in sight (e.g. "System" after coming back from "Functions"); while more entries are
 * below the edge, a fade with an arrow says so.
 */
@Composable
internal fun SettingsRail(selected: SettingsCategory, compact: Boolean, modifier: Modifier = Modifier, onSelect: (SettingsCategory) -> Unit) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        withFrameNanos { } // measured first, so the scroll range is known
        val step = with(density) { (RAIL_ITEM + RAIL_GAP).roundToPx() }
        scroll.scrollTo(((selected.ordinal - 1) * step).coerceAtLeast(0))
    }
    Box(modifier.width(settingsRailWidth(compact))) {
        Column(
            // Room around the items for their shadow (the scrolling column clips)
            Modifier.verticalScroll(scroll).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(RAIL_GAP),
        ) {
            val name = railNameStyle()
            for (c in SettingsCategory.entries) RailItem(c, c == selected, compact, name) { onSelect(c) }
            Spacer(Modifier.height(8.dp))
        }
        if (scroll.canScrollForward) {
            // Not clickable: taps go through to the entry below
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surface))),
                contentAlignment = Alignment.BottomCenter,
            ) { Icon(NorthstarIcons.Chevron, "More below", Modifier.size(22.dp).rotate(90f), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

private val RAIL_ITEM = 48.dp
private val RAIL_GAP = 6.dp
private val RAIL_SIDE = 12.dp
private val RAIL_ICON = 22.dp
private val RAIL_NAME_GAP = 10.dp

/** The names next to the icons: with a large system font all of them get smaller alike until the longest fits – never cut. */
@Composable
private fun railNameStyle(): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
    return remember(base, density) {
        // 4 dp on both sides of the column are for the shadow
        val room = with(density) { (settingsRailWidth(false) - 8.dp - RAIL_SIDE * 2 - RAIL_ICON - RAIL_NAME_GAP).toPx() }
        fun sized(k: Float) = base.copy(fontSize = base.fontSize * k)
        sized(shrinkToFit { k -> SettingsCategory.entries.all { measurer.measure(it.title, sized(k), softWrap = false, maxLines = 1).size.width + 1 <= room } })
    }
}

@Composable
private fun RailItem(c: SettingsCategory, selected: Boolean, compact: Boolean, name: TextStyle, onClick: () -> Unit) {
    val shape = CircleShape
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val fg = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface
    val symbol = if (focused) FocusInk else accentColors.ink
    Box(
        Modifier.fillMaxWidth().height(RAIL_ITEM).buttonFace(shape, MaterialTheme.colorScheme.surfaceContainerHigh, focused, selected, MaterialTheme.colorScheme.outlineVariant)
            .clip(shape).clickable(touch, frameAround(shape), role = Role.Tab, onClickLabel = c.title, onClick = onClick),
        contentAlignment = if (compact) Alignment.Center else Alignment.CenterStart,
    ) {
        if (compact) Icon(c.icon, c.title, Modifier.size(26.dp), tint = symbol)
        else Row(Modifier.padding(horizontal = RAIL_SIDE), verticalAlignment = Alignment.CenterVertically) {
            Icon(c.icon, null, Modifier.size(RAIL_ICON), tint = symbol)
            Text(c.title, color = fg, style = name, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = RAIL_NAME_GAP))
        }
    }
}

/**
 * Map theme as large buttons: the four used most, "More …" opens the full list (other bundled and imported
 * themes); below, what the chosen theme is for.
 */
@Composable
internal fun ThemeChoice(s: Settings, compact: Boolean, onReload: () -> Unit, onMore: () -> Unit) {
    val id = s.mapTheme
    val chosen = if (ThemeId.isImported(id)) null else MapTheme.of(id)
    val buttons = QUICK_THEMES.map { t -> ThemeButton(t.short, t == chosen) { if (id != t.name) { s.mapTheme = t.name; onReload() } } } +
        ThemeButton("More …", chosen == null || chosen !in QUICK_THEMES, onMore)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChips(buttons.map { it.label }, { buttons[it].selected }, height = 52.dp, perRow = if (compact) 3 else 5) { buttons[it].onClick() }
        val note = if (chosen == null) "${ThemeId.title(id)} · imported theme" else "${chosen.title} · ${chosen.note}"
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private class ThemeButton(val label: String, val selected: Boolean, val onClick: () -> Unit)

private val QUICK_THEMES = listOf(MapTheme.OFFROAD, MapTheme.GRAVEL, MapTheme.CITY, MapTheme.MOTORIDER)

private val MapTheme.short get() = title.removePrefix("Elevate ")

/**
 * [Segments] for a value that used to be a slider: large buttons instead of a thumb (easier with gloves). A value
 * set before between two steps highlights the nearest one.
 */
@Composable
internal fun StepSegments(title: String, steps: List<Float>, value: Float, label: (Float) -> String, note: String? = null, onSelect: (Float) -> Unit) {
    val nearest = steps.minBy { abs(it - value) }
    Segments(title, steps, nearest, label, note) { if (it != value) onSelect(it) }
}
