package app.northstar.ui

import app.northstar.core.units
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.northstar.core.gpx.BoundingBox
import app.northstar.core.gpx.GpxFolders
import app.northstar.core.gpx.GpxPart
import app.northstar.core.gpx.NaturalOrder
import app.northstar.core.gpx.PoiVisibility
import androidx.compose.ui.focus.focusRequester
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.gpx.GpxRepository
import kotlin.math.cos
import kotlin.math.max

/** Search and filter appear from this many tracks on – a short list doesn't need them. */
private const val SEARCH_FROM_TRACKS = 6

private enum class TrackFilter(val label: String) { ALL("All"), SHOWN("Shown"), HIDDEN("Hidden") }

@Composable
internal fun TracksPage(
    entries: List<GpxRepository.Entry>,
    hidden: Set<String>,
    activeKey: String?,
    actions: TrackActions,
    onBack: () -> Unit,
    onSettings: (SettingsSection?) -> Unit = {},
) {
    PageHeader("GPX", onBack)
    actions.sync?.let { SyncFolderRow(it) }
    // Two sections: files with tracks, and files with waypoints (POIs); a file with both is in each.
    // Order: by name (digits first, "Day 2" before "Day 10") or newest first
    val order: Comparator<GpxRepository.Entry> =
        if (actions.sortByDate) compareByDescending { it.file.lastModified() } else Comparator { a, b -> NaturalOrder.compare(a.title, b.title) }
    val trackFiles = entries.filter { it.gpx.tracks.isNotEmpty() }.sortedWith(order)
    val poiFiles = entries.filter { it.gpx.waypoints.isNotEmpty() }.sortedWith(order)
    if (entries.isNotEmpty()) Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Sort", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp))
        FilterChip("Name", !actions.sortByDate) { actions.onSortByDate(false) }
        FilterChip("Newest", actions.sortByDate) { actions.onSortByDate(true) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(TrackFilter.ALL) }
    val trackCount = trackFiles.sumOf { it.gpx.tracks.size }
    val searchable = trackCount >= SEARCH_FROM_TRACKS
    val shownEntries = if (!searchable) trackFiles else trackFiles.filter { e ->
        val keys = e.gpx.tracks.indices.map { e.trackKey(it) }
        val q = query.trim()
        val matches = q.isEmpty() || e.title.contains(q, ignoreCase = true) || e.gpx.tracks.any { it.name.contains(q, ignoreCase = true) }
        matches && when (filter) {
            TrackFilter.ALL -> true
            TrackFilter.SHOWN -> keys.any { it !in hidden }
            TrackFilter.HIDDEN -> keys.any { it in hidden }
        }
    }
    if (searchable) {
        SearchField(query) { query = it }
        Row(Modifier.padding(top = 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in TrackFilter.entries) {
                FilterChip(if (f == TrackFilter.ALL) "${f.label} $trackCount" else f.label, filter == f) { filter = f }
            }
        }
    }
    // The list keeps its scroll anchor when items are inserted above it, so a freshly
    // imported track could end up out of view – scroll to it instead
    val listState = rememberLazyListState()
    /** POI files opened or closed by hand (against their default). */
    var poisToggled by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // Files from subfolders of the sync folder (e.g. one per day) in groups; folders start closed
    val folderOf: (GpxRepository.Entry) -> String = { actions.folders[it.file.name].orEmpty() }
    val trackGroups = GpxFolders.group(shownEntries, folderOf)
    val poiGroups = GpxFolders.group(poiFiles, folderOf)
    var trackFoldersOpen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var poiFoldersOpen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val folderLine = MaterialTheme.colorScheme.outlineVariant
    var knownFiles by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(entries) {
        val names = entries.map { it.file.name }
        val known = knownFiles
        knownFiles = names.toSet()
        if (known == null) return@LaunchedEffect
        // Imports by hand have no folder: they are among the loose files, right below the title
        val added = trackGroups.firstOrNull { it.first.isEmpty() }?.second.orEmpty().indexOfFirst { it.file.name !in known }
        if (added >= 0) listState.animateScrollToItem(added + 1) // + the section title
    }
    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "tracksTitle") { TitleWithGear("Tracks", extra = { AddButton("Track", actions.onImport) }) { onSettings(SettingsSection.TRACKS) } }
        for ((folder, files) in trackGroups) {
            if (folder.isEmpty()) {
                items(files, key = { it.file.name }) { entry -> FileCard(entry, hidden, activeKey, query.trim(), actions) }
            } else {
                // While searching, folders with a match are open
                val open = folder in trackFoldersOpen || query.isNotBlank()
                item(key = "dir:tracks:$folder") {
                    val keys = files.flatMap { e -> e.gpx.tracks.indices.map { e.trackKey(it) } }
                    val shown = keys.count { it !in hidden }
                    FolderRow(
                        folder, plural(files.size, "file") + " · " + plural(keys.size, "track"), open, visibilityOf(shown, keys.size),
                        onVisible = { actions.onToggle(keys, shown < keys.size) }, active = !open && activeKey in keys,
                    ) { trackFoldersOpen = if (folder in trackFoldersOpen) trackFoldersOpen - folder else trackFoldersOpen + folder }
                }
                if (open) items(files, key = { it.file.name }) { entry ->
                    Box(Modifier.inFolder(folderLine)) { FileCard(entry, hidden, activeKey, query.trim(), actions) }
                }
            }
        }
        if (shownEntries.isEmpty()) item(key = "noTracks") { Hint(if (trackFiles.isEmpty()) "No tracks yet. Add a GPX or ZIP file with “+ Track” – or open one with “Northstar” from another app (e.g. a download or a messenger)." else "No track matches.") }
        item(key = "poisTitle") {
            TitleWithGear("POIs", extra = actions.onAddPoi?.let { add -> { AddButton("POI", add) } }) { onSettings(SettingsSection.POIS) }
        }
        // Each file with its POIs as single entries below it ("My POIs" opened, imported files on demand)
        for ((folder, files) in poiGroups) {
            val inFolder = folder.isNotEmpty()
            if (inFolder) item(key = "dir:poi:$folder") {
                val total = files.sumOf { it.gpx.waypoints.size }
                val shown = files.sumOf { e -> e.gpx.waypoints.count { PoiVisibility.isShown(hidden, e.poiKey, it) } }
                FolderRow(
                    folder, plural(files.size, "file") + " · " + plural(total, "POI"), folder in poiFoldersOpen, visibilityOf(shown, total),
                    onVisible = { files.forEach { actions.onPoiVisible(it, null, shown < total) } },
                ) { poiFoldersOpen = if (folder in poiFoldersOpen) poiFoldersOpen - folder else poiFoldersOpen + folder }
            }
            if (inFolder && folder !in poiFoldersOpen) continue
            val indent = if (inFolder) Modifier.inFolder(folderLine) else Modifier
            for (entry in files) {
                val name = entry.file.name
                val own = name == actions.ownPoiFile
                val open = own != (name in poisToggled)
                item(key = "poi:$name") {
                    Box(indent) { PoiCard(entry, own, hidden, actions, open) { poisToggled = if (name in poisToggled) poisToggled - name else poisToggled + name } }
                }
                if (open) itemsIndexed(entry.gpx.waypoints, key = { i, _ -> "poi:$name:$i" }) { _, w ->
                    Box(indent) {
                        PoiRow(
                            w, PoiVisibility.isShown(hidden, entry.poiKey, w), actions.poiColor, actions.onPoiInfo,
                            onShow = { actions.onShowPoi(w) }, onVisible = { actions.onPoiVisible(entry, w, it) },
                            onChange = { actions.onChangePoi(entry, w, it) }, onDelete = { actions.onDeletePoi(entry, w) },
                        )
                    }
                }
            }
        }
        if (poiFiles.isEmpty()) item(key = "noPois") { Hint("No POIs yet. “+ POI” adds one from the search; a GPX file with waypoints (e.g. fuel, camping, viewpoints) comes in with “+ Track”.") }
        if (actions.recordings.isNotEmpty()) {
            item(key = "recTitle") { SectionTitle("Recordings") }
            val recs = if (actions.sortByDate) actions.recordings.sortedByDescending { it.dateMs }
                else actions.recordings.sortedWith { a, b -> NaturalOrder.compare(a.title, b.title) }
            items(recs, key = { "rec:" + it.file.name }) { r -> RecordingCard(r, actions) }
        }
    }
}

/**
 * The synced folder: its name and what the last sync did, "Sync" to run it now; a tap on the text picks another
 * folder. Without a folder: a short explanation and "Choose folder".
 */
@Composable
private fun SyncFolderRow(sync: SyncFolderUi) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(TileShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(tileBorder(), TileShape).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NorthstarIcons.Sync, null, Modifier.size(24.dp), tint = if (sync.label != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Choose sync folder", onClick = sync.onChoose)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(sync.label?.let { "Sync folder: $it" } ?: "Sync folder", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    sync.busy -> "Syncing …"
                    sync.label == null -> "Keep tracks, POIs and recordings in step with e.g. Google Drive (via a sync app)"
                    else -> sync.status ?: "tracks · poi · recordings"
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (sync.label == null) {
            FilledTonalButton(onClick = sync.onChoose, modifier = Modifier.height(44.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Choose folder") }
        } else {
            FilledTonalButton(onClick = sync.onSync, enabled = !sync.busy, modifier = Modifier.height(44.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Sync") }
        }
    }
}

/** "+ Track", "+ POI" beside a section title. */
@Composable
private fun AddButton(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.height(44.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
        Icon(NorthstarIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(text)
    }
}

/** Section title with a gear on the right that opens the matching settings. */
@Composable
private fun TitleWithGear(title: String, extra: (@Composable () -> Unit)? = null, onGear: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SectionTitle(title) }
        extra?.let { it(); Spacer(Modifier.width(8.dp)) }
        GearButton("$title settings", onClick = onGear)
    }
}


/**
 * The waypoints (POIs) of one GPX file: count; a tap lists them one by one ([PoiRow]), where each has its own pencil,
 * bin and eye. "My POIs" ([own]) has nothing but the arrow; an imported file can also be renamed, deleted and
 * hidden as a whole, as a file with tracks.
 */
@Composable
private fun PoiCard(entry: GpxRepository.Entry, own: Boolean, hidden: Set<String>, actions: TrackActions, open: Boolean, onOpen: () -> Unit) {
    var confirmDelete by remember(entry.file.name) { mutableStateOf(false) }
    val wpts = entry.gpx.waypoints
    val shown = wpts.count { PoiVisibility.isShown(hidden, entry.poiKey, it) }
    GpxRow(
        entry.title,
        plural(wpts.size, "POI") + (wpts.mapNotNull { it.name?.takeIf(String::isNotBlank) }.take(3).takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = " · ") ?: ""),
        onClick = onOpen,
        picture = { PictureBox { Icon(NorthstarIcons.MyLocation, null, Modifier.size(24.dp), tint = if (shown > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) } },
        buttons = {
            if (!own) {
                FileButtons(entry, actions, rename = true) { confirmDelete = true }
                VisibilityButton(
                    when (shown) { 0 -> ToggleableState.Off; wpts.size -> ToggleableState.On; else -> ToggleableState.Indeterminate },
                ) { actions.onPoiVisible(entry, null, shown < wpts.size) }
            }
            val turn by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
            IconButton(onClick = onOpen) { Icon(NorthstarIcons.Chevron, if (open) "Hide the list" else "List the POIs", Modifier.rotate(turn)) }
        },
        below = { DeletePartQuestion(confirmDelete, entry, GpxPart.POIS, actions) { confirmDelete = false } },
    )
}
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NorthstarIcons.Search, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f).padding(start = 10.dp)) {
            if (query.isEmpty()) Text("Search tracks", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                query, onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            )
        }
        if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(NorthstarIcons.Close, "Clear search") }
    }
}

@Composable
private fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit) = RaisedChip(text, selected, height = 40.dp, onClick = onClick)

/**
 * One GPX file: a card with a small picture of the route. A file with one track (most) is a single row; files with
 * several tracks (e.g. ACT days, TET sections) are collapsed, the eye shows/hides all of their tracks at once.
 * The followed track is highlighted. The bin behind the name deletes the tracks (asked first).
 */
@Composable
private fun FileCard(entry: GpxRepository.Entry, hidden: Set<String>, activeKey: String?, query: String, actions: TrackActions) {
    var confirmDelete by remember(entry.file.name) { mutableStateOf(false) }
    val tracks = entry.gpx.tracks
    val keys = remember(entry) { tracks.indices.map { entry.trackKey(it) } }
    val multi = tracks.size > 1
    var expanded by rememberSaveable(entry.file.name) { mutableStateOf(false) }
    // While searching, files open when the match is one of their tracks
    val matching = if (multi && query.isNotEmpty() && !entry.title.contains(query, ignoreCase = true)) {
        tracks.indices.filter { tracks[it].name.contains(query, ignoreCase = true) }
    } else null
    val open = expanded || matching != null
    val activeIndex = keys.indexOf(activeKey).takeIf { it >= 0 }
    val details = listOfNotNull(
        plural(tracks.size, "track").takeIf { multi },
        units.longDistance(tracks.sumOf { it.lengthMeters }),
        plural(entry.gpx.waypoints.size, "waypoint").takeIf { entry.gpx.waypoints.isNotEmpty() },
    ).joinToString(" · ")
    val active = activeIndex != null
    GpxRow(
        entry.title, details, active = active,
        onClick = { if (multi) expanded = !expanded else entry.gpx.boundingBox?.let(actions.onZoomTo) },
        picture = { RouteThumb(tracks, if (active) MaterialTheme.colorScheme.primary else Color(0xFFCFE5EC)) },
        more = {
            // Collapsed: still show which section is being followed
            if (multi && !open && activeIndex != null) {
                Text(
                    "Following: ${tracks[activeIndex].name}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        },
        buttons = {
            // Files with several tracks have no ⓘ (with its pencil): they are renamed here
            FileButtons(entry, actions, rename = multi) { confirmDelete = true }
            val shown = keys.count { it !in hidden }
            VisibilityButton(
                when (shown) { 0 -> ToggleableState.Off; keys.size -> ToggleableState.On; else -> ToggleableState.Indeterminate },
            ) { actions.onToggle(keys, shown < keys.size) }
            if (multi) {
                val turn by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(NorthstarIcons.Chevron, if (open) "Collapse" else "Expand", Modifier.rotate(turn))
                }
            } else {
                InfoButton(tracks[0], keys[0], actions, entry)
                actions.onSimulate?.let { simulate ->
                    IconButton(onClick = { simulate(tracks[0]) }) { Icon(NorthstarIcons.Play, "Simulate ride (test)") }
                }
                FollowButton(isActive = activeIndex == 0, actions) { actions.onFollow(keys[0]) }
            }
        },
        below = {
            DeletePartQuestion(confirmDelete, entry, GpxPart.TRACKS, actions) { confirmDelete = false }
            if (multi) {
                AnimatedVisibility(visible = open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    // Sections indented under the file, a line on the left ties them to it
                    val line = MaterialTheme.colorScheme.outlineVariant
                    Column(
                        Modifier.fillMaxWidth().padding(start = 33.dp, end = 8.dp, bottom = 10.dp)
                            .drawBehind { drawLine(line, Offset(0f, 0f), Offset(0f, size.height), 2.dp.toPx()) }
                            .padding(start = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (i in matching ?: tracks.indices) TrackRow(tracks[i], keys[i], hidden, keys[i] == activeKey, actions)
                    }
                }
            }
        },
    )
}

/** One track of a file with several tracks. */
@Composable
private fun TrackRow(track: Track, key: String, hidden: Set<String>, isActive: Boolean, actions: TrackActions) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VisibilityButton(if (key in hidden) ToggleableState.Off else ToggleableState.On) { actions.onToggle(listOf(key), key in hidden) }
        Row(
            Modifier.weight(1f).combinedClickable(onClick = { actions.onZoomTo(track.boundingBox) }).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                track.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                units.longDistance(track.lengthMeters), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, modifier = Modifier.padding(start = 8.dp, end = 4.dp),
            )
        }
        InfoButton(track, key, actions)
        actions.onSimulate?.let { simulate ->
            IconButton(onClick = { simulate(track) }) { Icon(NorthstarIcons.Play, "Simulate ride (test)") }
        }
        FollowButton(isActive, actions) { actions.onFollow(key) }
    }
}

/** ⓘ of a track: opens its figures (surface, climb, fuel, obstacles) and its color as a popup. */
@Composable
private fun InfoButton(track: Track, key: String, actions: TrackActions, entry: GpxRepository.Entry? = null) {
    var open by remember(track) { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(NorthstarIcons.Info, "Track info") }
    if (open) TrackInfoDialog(track, key, actions, entry) { open = false }
}

@Composable
private fun TrackInfoDialog(track: Track, key: String, actions: TrackActions, entry: GpxRepository.Entry?, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    val rename = actions.onRename?.takeIf { entry != null }
    if (renaming && rename != null && entry != null) RenameDialog(entry.title, { renaming = false }) { rename(entry, it); renaming = false; onDismiss() }
    // Reading the map along the track takes a moment for long tracks: "Analysing …" until then
    val summary by androidx.compose.runtime.produceState<TrackSummary?>(null, track) {
        value = runCatching { actions.onInfo(track) }.getOrNull() ?: TrackSummary(null, null, null, null, null, 0, app.northstar.core.nav.RideTime.hours(track.lengthMeters / 1000, null))
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(track.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(units.longDistance(track.lengthMeters), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (rename != null) { RoundButton(NorthstarIcons.Edit, "Rename", { renaming = true }); Spacer(Modifier.width(8.dp)) }
                    RoundButton(NorthstarIcons.Close, "Close", onDismiss)
                }
                // Header stays, tiles and color scroll on a short screen (small phone)
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    FigureTiles(summary, null)
                    ColorRow("Color on the map", TRACK_COLORS, actions.colors[key] ?: 0, autoLabel = "As in Settings › Tracks") { actions.onColor(key, it) }
                }
            }
        }
    }
}

/** Small picture of the route(s) of a file. */
@Composable
private fun RouteThumb(tracks: List<Track>, color: Color) {
    val lines = remember(tracks) { thumbLines(tracks) }
    Box(
        Modifier.size(48.dp).background(NorthstarColors.Night, RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            for (line in lines) {
                val path = Path()
                for (i in line.indices step 2) {
                    val x = line[i] * size.width; val y = line[i + 1] * size.height
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** Track shapes fitted into the unit square (x, y pairs; north up, aspect kept), at most ~60 points per track. */
internal fun thumbLines(tracks: List<Track>): List<FloatArray> {
    val pts = tracks.flatMap { it.points }
    if (pts.isEmpty()) return emptyList()
    val midLat = (pts.minOf { it.lat } + pts.maxOf { it.lat }) / 2
    val k = cos(Math.toRadians(midLat))
    val minX = pts.minOf { it.lon } * k; val maxX = pts.maxOf { it.lon } * k
    val minY = pts.minOf { it.lat }; val maxY = pts.maxOf { it.lat }
    val span = max(max(maxX - minX, maxY - minY), 1e-9)
    val ox = (1 - (maxX - minX) / span) / 2; val oy = (1 - (maxY - minY) / span) / 2
    return tracks.filter { it.points.size >= 2 }.map { t ->
        val step = max(1, t.points.size / 60)
        val idx = (t.points.indices step step).toMutableList().apply { if (last() != t.points.lastIndex) add(t.points.lastIndex) }
        FloatArray(idx.size * 2).also { a ->
            idx.forEachIndexed { j, i ->
                val p = t.points[i]
                a[2 * j] = (ox + (p.lon * k - minX) / span).toFloat()
                a[2 * j + 1] = (oy + (maxY - p.lat) / span).toFloat()
            }
        }
    }
}

/** Shown on the map (eye) or hidden (crossed-out eye); half-bright: only some tracks of the file are shown. */
@Composable
internal fun VisibilityButton(state: ToggleableState, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (state == ToggleableState.Off) NorthstarIcons.Hidden else NorthstarIcons.Visible,
            if (state == ToggleableState.Off) "Show on the map" else "Hide on the map",
            tint = when (state) {
                ToggleableState.On -> MaterialTheme.colorScheme.primary
                ToggleableState.Indeterminate -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                ToggleableState.Off -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

/** "Start" (asks: navigate to the start or follow now) – or, for the followed track, the badge "Following". */
@Composable
private fun FollowButton(isActive: Boolean, actions: TrackActions, onFollow: () -> Unit) {
    if (isActive) {
        // The followed track: a tap on "Following" offers reverse and stop
        var menu by remember { mutableStateOf(false) }
        Box {
            Row(
                Modifier.padding(horizontal = 4.dp).depth(CircleShape, MaterialTheme.colorScheme.primary, pressed = true).clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Reverse or stop") { menu = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).background(MaterialTheme.colorScheme.onPrimary, CircleShape))
                Text(
                    "Following", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp),
                )
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(
                    { Text("Reverse direction", style = MaterialTheme.typography.titleMedium) }, { menu = false; actions.onReverse() },
                    leadingIcon = { Icon(NorthstarIcons.Swap, null) }, modifier = Modifier.heightIn(min = 56.dp),
                )
                DropdownMenuItem(
                    { Text("Stop following", style = MaterialTheme.typography.titleMedium) }, { menu = false; actions.onFollow(null) },
                    leadingIcon = { Icon(NorthstarIcons.Stop, null, tint = NorthstarColors.Danger) }, modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
    } else {
        FilledTonalButton(onClick = onFollow, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(44.dp)) { Text("Start") }
    }
}

/**
 * Right behind a file's name: [rename] adds a pencil (files without the ⓘ dialog), then the bin – kept apart from
 * the eye by a gap, so a glove doesn't hit the wrong one.
 */
@Composable
private fun FileButtons(entry: GpxRepository.Entry, actions: TrackActions, rename: Boolean, onDelete: () -> Unit) {
    val onRename = actions.onRename?.takeIf { rename }
    var renaming by remember { mutableStateOf(false) }
    if (renaming && onRename != null) RenameDialog(entry.title, { renaming = false }) { onRename(entry, it); renaming = false }
    if (onRename != null) IconButton(onClick = { renaming = true }) { Icon(NorthstarIcons.Edit, "Rename", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    IconButton(onClick = onDelete) { Icon(NorthstarIcons.Delete, "Delete file", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    Spacer(Modifier.width(20.dp))
}

/** Delete this half of the file? If it holds tracks and POIs, the question says that the others stay. */
@Composable
private fun DeletePartQuestion(asked: Boolean, entry: GpxRepository.Entry, part: GpxPart, actions: TrackActions, onClose: () -> Unit) {
    val question = when {
        part.isAllOf(entry.gpx) -> "Delete “${entry.title}”?"
        part == GpxPart.POIS -> "Delete the POIs of “${entry.title}”? The tracks stay."
        else -> "Delete the tracks of “${entry.title}”? The POIs stay."
    }
    DeleteQuestion(asked, entry.title, onClose, question) { onClose(); actions.onDelete(entry, part) }
}

/** Asks for a new name ([current] to start from); Save is offered for a changed, non-empty name. */
@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(current, androidx.compose.ui.text.TextRange(0, current.length))) }
    val name = text.text.trim()
    val ok = name.isNotEmpty() && name != current
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Rename", style = MaterialTheme.typography.titleLarge)
                androidx.compose.material3.OutlinedTextField(
                    text, { text = it.copy(text = it.text.take(80)) }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (ok) onSave(name) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onSave(name) }, enabled = ok, modifier = Modifier.height(48.dp)) { Text("Save") }
                }
            }
        }
    }
}
/** A finished ride recording: name, date and length; "Add" takes it into the track list (then it can be followed, renamed …). */
@Composable
private fun RecordingCard(r: RecordingItem, actions: TrackActions) {
    Row(
        Modifier.fillMaxWidth().clip(TileShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(tileBorder(), TileShape)
            .padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).background(NorthstarColors.Night, RoundedCornerShape(14.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(NorthstarIcons.Record, null, Modifier.size(20.dp), tint = NorthstarColors.Danger) }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val date = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(java.util.Date(r.dateMs)) + ", " + units.clock(r.dateMs)
            Text(listOfNotNull(date, r.lengthM?.let { units.longDistance(it) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(
            onClick = { actions.onAddRecording(r.file) }, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(44.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
            border = BorderStroke(1.dp, NorthstarColors.MapCardLine),
        ) { Text("Add to tracks") }
    }
}