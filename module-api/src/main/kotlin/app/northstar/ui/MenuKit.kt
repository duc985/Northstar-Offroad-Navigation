package app.northstar.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

// Building blocks of Northstar's menu pages – shared by the app and the modules, so module pages look the same.

/** Corner radius of tiles and cards. */
val TileShape = RoundedCornerShape(24.dp)

/** Thin light outline of tiles. */
@Composable
fun tileBorder(): BorderStroke = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

/** Round back button, the page title, an optional action (e.g. an "Add map" button) on the right. */
@Composable
fun PageHeader(title: String, onBack: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(NorthstarIcons.Back, "Back", onBack)
        Text(
            title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 14.dp, end = 8.dp),
        )
        action?.invoke()
    }
}

/** Round icon button on a raised background (back, info). */
@Composable
fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = CircleShape, color = Color.Transparent,
        modifier = Modifier.size(52.dp).depth(CircleShape, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.outlineVariant).framedOnFocus(CircleShape),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, description, Modifier.size(24.dp)) }
    }
}

/** A card holding rows (switches, list entries). */
@Composable
fun Card(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = TileShape, color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().depth(TileShape, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(vertical = 4.dp), content = content)
    }
}

/** One tile of a grid: rounded, outlined, optionally clickable; [on] tints it (a switched-on option). */
@Composable
fun Tile(modifier: Modifier = Modifier, on: Boolean = false, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val color = if (on) accentColors.soft else MaterialTheme.colorScheme.surfaceContainerHigh
    val line = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
    val look = modifier.depth(TileShape, color, line)
    val inner: @Composable () -> Unit = { Column(Modifier.padding(14.dp), content = content) }
    if (onClick != null) Surface(onClick = onClick, modifier = look.buttonsInside().framedOnFocus(TileShape), shape = TileShape, color = Color.Transparent, content = inner)
    else Surface(modifier = look, shape = TileShape, color = Color.Transparent, content = inner)
}

/**
 * Tiles side by side in rows of [columns] with equal width and, per row, equal height; a short last row keeps the
 * width. [tile] gets the modifier for its tile.
 */
@Composable
fun <T> TileGrid(items: List<T>, columns: Int = 2, tile: @Composable RowScope.(item: T, modifier: Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in items.chunked(columns)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (item in row) tile(item, Modifier.weight(1f).fillMaxHeight())
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Icon in a tinted rounded square (tiles, menu entries). */
@Composable
fun IconSquare(icon: ImageVector, size: Dp = 42.dp) {
    Box(
        Modifier.size(size).background(accentColors.soft, RoundedCornerShape(size * 0.33f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size * 0.55f)) }
}

/** Tiles with an icon, text and switch in one row ([ToggleTile]): two side by side on a wide screen, else one per row. */
@Composable
fun ToggleGrid(vararg tiles: @Composable (Modifier) -> Unit) {
    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 700.dp
    TileGrid(tiles.asList(), columns = if (wide) 2 else 1) { t, m -> t(m) }
}

/**
 * A switch as a flat tile: icon, name with a line below, switch on the right; switched on = tinted. [action]: e.g. a
 * gear beside the switch; [legend]: something small below the text.
 */
@Composable
fun ToggleTile(
    icon: ImageVector, title: String, description: String, checked: Boolean, modifier: Modifier = Modifier,
    enabled: Boolean = true, action: (@Composable () -> Unit)? = null, legend: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit,
) {
    val on = checked && enabled
    Surface(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        modifier = modifier.heightIn(min = 70.dp).depth(
            TileShape, if (on) accentColors.soft else MaterialTheme.colorScheme.surfaceContainerHigh,
            if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant,
        ).buttonsInside().framedOnFocus(TileShape),
        shape = TileShape, color = Color.Transparent,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconSquare(icon)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                legend?.invoke()
            }
            action?.let { Box(Modifier.padding(end = 10.dp)) { it() } }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

/** Small upper-case label above a group. */
@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(Locale.US), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 2.dp),
    )
}

@Composable
fun Hint(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

@Composable
fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun ToggleRow(title: String, description: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (description.isNotEmpty()) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun DangerButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = NorthstarColors.Danger, contentColor = NorthstarColors.Night),
    ) { Text(text) }
}
