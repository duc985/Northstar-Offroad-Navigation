package app.northstar.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    REMOTE("Remote", "Remote control"),
    LORA("LoRa", "LoRa group ride"),
    SYSTEM("System", "Units & system");

    val icon: ImageVector get() = when (this) {
        DASHBOARD -> NorthstarIcons.Cockpit
        MAP -> NorthstarIcons.Layers
        TRACKS -> NorthstarIcons.Route
        POIS -> NorthstarIcons.Flag
        GPS_FUEL -> NorthstarIcons.Fuel
        OBD -> NorthstarIcons.Engine
        REMOTE -> RemoteIcon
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

/** The categories one below the other; the chosen one pressed in and in the accent color (like [RaisedChip]). */
@Composable
internal fun SettingsRail(selected: SettingsCategory, compact: Boolean, modifier: Modifier = Modifier, onSelect: (SettingsCategory) -> Unit) {
    Column(
        // Room around the items for their shadow (the scrolling column clips)
        modifier.width(settingsRailWidth(compact)).verticalScroll(rememberScrollState()).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (c in SettingsCategory.entries) RailItem(c, c == selected, compact) { onSelect(c) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RailItem(c: SettingsCategory, selected: Boolean, compact: Boolean, onClick: () -> Unit) {
    val shape = SegmentShape
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.fillMaxWidth().height(54.dp).depth(shape, bg, if (selected) null else MaterialTheme.colorScheme.outlineVariant, pressed = selected)
            .clip(shape).clickable(role = Role.Tab, onClickLabel = c.title, onClick = onClick),
        contentAlignment = if (compact) Alignment.Center else Alignment.CenterStart,
    ) {
        if (compact) Icon(c.icon, c.title, Modifier.size(26.dp), tint = fg)
        else Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(c.icon, null, Modifier.size(22.dp), tint = fg)
            Text(
                c.title, color = fg, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp),
            )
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
    val perRow = if (compact) 3 else 5
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in buttons.chunked(perRow)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (b in row) RaisedChip(b.label, b.selected, Modifier.weight(1f), height = 52.dp, shape = SegmentShape, onClick = b.onClick)
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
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

/** Remote control (a hand-held remote with signal arcs), for the rail. */
private val RemoteIcon: ImageVector = ImageVector.Builder("Remote", 24.dp, 24.dp, 24f, 24f)
    .addPath(
        addPathNodes(
            "M15,9H9c-0.55,0 -1,0.45 -1,1v12c0,0.55 0.45,1 1,1h6c0.55,0 1,-0.45 1,-1V10c0,-0.55 -0.45,-1 -1,-1zM12,15c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2z" +
                "M7.05,6.05l1.41,1.41C9.37,6.56 10.62,6 12,6s2.63,0.56 3.54,1.46l1.41,-1.41C15.68,4.78 13.93,4 12,4s-3.68,0.78 -4.95,2.05z" +
                "M12,0C8.96,0 6.21,1.23 4.22,3.22l1.41,1.41C7.26,3.01 9.51,2 12,2s4.74,1.01 6.36,2.64l1.41,-1.41C17.79,1.23 15.04,0 12,0z",
        ),
        fill = SolidColor(Color.Black),
    )
    .build()
