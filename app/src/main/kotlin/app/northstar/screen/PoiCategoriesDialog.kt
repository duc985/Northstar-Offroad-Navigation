package app.northstar.screen

import app.northstar.ui.framedOnFocus
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import app.northstar.ui.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.northstar.core.gpx.PoiKind
import app.northstar.core.search.MapPoiCategory
import app.northstar.map.PoiIcons
import app.northstar.map.ThemeSymbols
import app.northstar.settings.Settings
import app.northstar.ui.MapSymbol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Symbol of a category in the list with a map theme whose symbols are not at hand (else the theme's own, [ThemeSymbols]). */
private val MapPoiCategory.kind: PoiKind
    get() = when (this) {
        MapPoiCategory.FUEL -> PoiKind.FUEL
        MapPoiCategory.WORKSHOP -> PoiKind.REPAIR
        MapPoiCategory.LODGING -> PoiKind.LODGING
        MapPoiCategory.FOOD -> PoiKind.FOOD
        MapPoiCategory.WATER -> PoiKind.WATER
        MapPoiCategory.VIEWPOINT -> PoiKind.SCENIC
        MapPoiCategory.PARKING -> PoiKind.PARKING
        MapPoiCategory.SHOPS -> PoiKind.SHOP
        MapPoiCategory.EMERGENCY -> PoiKind.MEDICAL
        MapPoiCategory.REST -> PoiKind.CAMPING
        MapPoiCategory.SIGHTS -> PoiKind.FLAG
        MapPoiCategory.SERVICES -> PoiKind.INFO
    }

/**
 * Gear of "Map POIs": which categories the map shows. The choice is applied when the dialog closes ("Apply", ✕ or Back),
 * so the map reloads once and not with every switch. Choosing categories also switches the map POIs on.
 */
@Composable
internal fun PoiCategoriesDialog(settings: Settings, onReload: () -> Unit, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(settings.mapPoiCategories) }
    fun close() {
        onDismiss()
        if (chosen != settings.mapPoiCategories) {
            settings.mapPoiCategories = chosen
            settings.hidePois = false
            onReload()
        }
    }
    ToolDialog("Map POIs", ::close, scroll = false) {
        val color = MaterialTheme.colorScheme.primary.toArgb()
        val icons = remember(color) { PoiIcons().let { p -> MapPoiCategory.entries.associateWith { p.androidBitmap(it.kind, color, 72).asImageBitmap() } } }
        val context = LocalContext.current
        val symbols by produceState<Map<MapPoiCategory, ImageBitmap>>(emptyMap()) {
            value = withContext(Dispatchers.IO) { ThemeSymbols.load(context, settings.mapTheme, 72).mapValues { it.value.asImageBitmap() } }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Two columns side by side only where the names fit (not on a phone in portrait)
            val columns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 2 else 1
            for (pair in MapPoiCategory.entries.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in pair) {
                    val on = c in chosen
                    Surface(
                        checked = on, onCheckedChange = { chosen = if (it) chosen + c else chosen - c }, modifier = Modifier.weight(1f).heightIn(min = 60.dp).framedOnFocus(RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            val symbol = symbols[c]
                            if (symbol != null) MapSymbol(symbol, 28.dp) else icons[c]?.let { Image(it, null, Modifier.size(28.dp)) }
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(c.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(checked = on, onCheckedChange = null)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelButton("Standard", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f)) { chosen = MapPoiCategory.DEFAULT }
            PanelButton("Apply", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Modifier.weight(1f)) { close() }
        }
    }
}
