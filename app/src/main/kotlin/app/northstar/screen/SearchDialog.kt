package app.northstar.screen

import app.northstar.ui.frameAround
import app.northstar.ui.FocusInk
import app.northstar.ui.buttonFace
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import app.northstar.ui.buttonsInside
import app.northstar.ui.NorthstarColors
import app.northstar.core.units
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.northstar.core.distanceMeters
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.PoiKind
import app.northstar.core.search.distanceLabel
import app.northstar.core.search.NamedPlace
import app.northstar.core.search.PlaceHit
import app.northstar.core.search.SearchCategory
import app.northstar.map.NorthstarMap
import app.northstar.map.PoiIcons
import app.northstar.search.Destination
import app.northstar.search.MapSearch
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.mapsforge.core.model.LatLong

/** Offline search in the installed maps around the rider or where the map looks; a tap on a result shows it on the map. */
@Composable
internal fun SearchDialog(
    map: NorthstarMap, camera: MapCamera, position: LatLong?,
    /** Set: a tap on a result hands it over (e.g. "Add POI") instead of making it the destination. */
    title: String = "Search", onPick: ((NamedPlace) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val search = remember(map) { MapSearch(map.dataStore) }
    // From the rider while the map follows the position, else from where the map looks
    val center = remember { position?.takeIf { camera.follow } ?: map.center }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<SearchCategory?>(null) }
    var hits by remember { mutableStateOf<List<PlaceHit>?>(emptyList()) }
    // Where to search: the installed maps (offline) or a search module (online) – the rider picks, never automatic
    val modules by app.northstar.modules.Modules.enabled.collectAsState()
    val onlineSearches = modules.mapNotNull { it.placeSearch }
    var sourceLabel by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val online = onlineSearches.firstOrNull { it.label == sourceLabel }
    var onlineError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query, category, online) {
        onlineError = null
        if (online != null) {
            if (query.trim().length < 3) { hits = emptyList(); return@LaunchedEffect }
            hits = null
            delay(700) // every online search counts against the service's limit: wait until the rider stops typing
            val here = GeoPoint(center.latitude, center.longitude)
            hits = try {
                withContext(Dispatchers.IO) { online.search(query.trim(), here, 10) }
                    .map { PlaceHit(it, distanceMeters(here, GeoPoint(it.lat, it.lon))) }
            } catch (e: app.northstar.core.route.RoutingException) {
                onlineError = e.message; emptyList()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onlineError = "Search failed: ${e.message?.take(80) ?: e.javaClass.simpleName}"; emptyList()
            }
            return@LaunchedEffect
        }
        val cat = category
        if (cat == null && query.trim().length < 2) { hits = emptyList(); return@LaunchedEffect }
        hits = null
        if (cat == null) delay(250) // typing on cancels this one
        hits = withContext(Dispatchers.IO) {
            if (cat != null) search.nearest(cat, center.latitude, center.longitude) { ensureActive() }
            else search.search(query, center.latitude, center.longitude) { ensureActive() }
        }
    }
    val focus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    ToolDialog(title, onDismiss, scroll = false) {
        // Offline (maps) or online (search module): shown when a search module is on
        if (onlineSearches.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceChip("Maps (offline)", online == null) { sourceLabel = null }
            for (s in onlineSearches) SourceChip(s.label, online === s) { sourceLabel = s.label; category = null }
        }
        // Categories: the nearest fuel station, café, hotel … first (no typing needed). Hidden while typing: with the
        // keyboard open in landscape they would leave room for only one result
        if (online == null && query.isEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in SearchCategory.entries) {
                CategoryChip(c, c == category) {
                    category = if (category == c) null else c
                    query = ""
                    focusManager.clearFocus(); keyboard?.hide()
                }
            }
        }
        OutlinedTextField(
            query, { query = it.take(60); category = null }, singleLine = true,
            placeholder = { Text("Town, street or place") },
            leadingIcon = { Icon(NorthstarIcons.Search, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // The keyboard covers half the screen in landscape: Search hides it so the results show
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focusManager.clearFocus(); keyboard?.hide() }),
            modifier = Modifier.fillMaxWidth().typedByTouch().focusRequester(focus),
        )
        val list = hits
        when {
            online != null && list == null -> ToolHint("Searching online …")
            online != null && onlineError != null -> ToolHint(onlineError!!)
            online != null && list!!.isEmpty() && query.trim().length >= 3 -> ToolHint("Nothing found online")
            online != null && list!!.isEmpty() -> ToolHint("Searches addresses and places online – type at least 3 letters")
            list == null -> ToolHint("Searching the maps …")
            list.isEmpty() && category != null -> ToolHint("No ${category!!.label.lowercase()} in the maps within ~${units.distance(category!!.reachM, 0)}")
            list.isEmpty() && query.trim().length >= 2 -> ToolHint("Nothing found in the maps around here")
            list.isEmpty() -> ToolHint("Searches the installed maps (offline): towns within ~${units.distance(100_000.0, 0)}, streets and places within ~${units.distance(10_000.0, 0)}")
            else -> LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.5f).dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list) { h ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable {
                                if (onPick != null) { onPick(h.place); onDismiss(); return@clickable }
                                Destination.set(h.place)
                                camera.showPlace(h.place.lat, h.place.lon)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(h.place.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(h.place.kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(distanceLabel(h.distanceM), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Box(
        Modifier.heightIn(min = 48.dp)
            .buttonFace(CircleShape, NorthstarColors.Tile, focused, selected, null).clip(CircleShape)
            .clickable(touch, frameAround(CircleShape), role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            color = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private val CHIP_BLUE = 0xFF1E88E5.toInt()

@Composable
private fun CategoryChip(c: SearchCategory, selected: Boolean, onClick: () -> Unit) {
    val icon = remember(c) {
        val icons = PoiIcons()
        when (c) {
            SearchCategory.FUEL -> icons.androidBitmap(PoiKind.FUEL, CHIP_BLUE, 72)
            SearchCategory.CAFE -> icons.cafe(CHIP_BLUE, 72)
            SearchCategory.HOTEL -> icons.androidBitmap(PoiKind.LODGING, CHIP_BLUE, 72)
            SearchCategory.RESTAURANT -> icons.androidBitmap(PoiKind.FOOD, CHIP_BLUE, 72)
            SearchCategory.WORKSHOP -> icons.androidBitmap(PoiKind.REPAIR, CHIP_BLUE, 72)
        }.asImageBitmap()
    }
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Row(
        Modifier.heightIn(min = 52.dp)
            .buttonFace(CircleShape, NorthstarColors.Tile, focused, selected, null).clip(CircleShape)
            .clickable(touch, frameAround(CircleShape), role = Role.Button, onClick = onClick).padding(start = 8.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Image(icon, null, Modifier.size(36.dp))
        Text(
            c.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp),
            color = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface,
        )
    }
}


/**
 * The chosen destination on the map: name, distance from the rider, × removes it (and ends the navigation to it).
 * Navigate offline/online sits below it ([RoutePanel]).
 */
@Composable
internal fun DestinationCard(place: NamedPlace, from: LatLong?, onShow: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(NorthstarColors.MapCard).buttonsInside().clickable(onClick = onShow)
            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFFE53935)))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(place.name, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val d = from?.let { distanceMeters(GeoPoint(it.latitude, it.longitude), GeoPoint(place.lat, place.lon)) }
            // Distance first: in the narrow dashboard map the end is cut off
            // and there the kind is left out rather than cut
            var tight by remember(place) { mutableStateOf(false) }
            Text(
                listOfNotNull(d?.let(::distanceLabel), place.kind.takeIf { !tight || d == null }).joinToString(" · "), color = NorthstarColors.Muted, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.isLineEllipsized(0)) tight = true },
            )
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Remove destination") {
                Destination.set(null); app.northstar.routing.RouteNavigator.stop()
            },
            contentAlignment = Alignment.Center,
        ) { Icon(NorthstarIcons.Close, "Remove destination", tint = Color.White) }
    }
}
