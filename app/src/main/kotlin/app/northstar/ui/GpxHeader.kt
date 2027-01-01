package app.northstar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// The top of the GPX page, kept low so that the list gets the height: title with search and sync, filter and sort in one row.

/** Below this width (at normal font size) filter and sort only fit side by side without the word on the sort button. */
private val NARROW_FILTER_ROW = 400.dp

internal enum class TrackFilter(val label: String) { ALL("All"), SHOWN("Shown"), HIDDEN("Hidden") }

/**
 * Title of the GPX page: below "GPX" the sync folder and when it was last synced (a tap picks another folder), on the
 * right search ([onSearch] null = not offered) and sync.
 */
@Composable
internal fun GpxHeader(sync: SyncFolderUi?, onBack: () -> Unit, onSearch: (() -> Unit)?) {
    var explain by remember { mutableStateOf(false) }
    if (explain && sync != null) SyncFolderDialog({ explain = false }) { explain = false; sync.onChoose() }
    val choose: () -> Unit = { if (sync?.label == null) explain = true else sync.onChoose() }
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(NorthstarIcons.Back, "Back", onBack)
        Column(
            Modifier.weight(1f).padding(start = 6.dp, end = 8.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                .then(if (sync != null) Modifier.clickable(role = Role.Button, onClickLabel = "Choose sync folder", onClick = choose) else Modifier)
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("GPX", style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            if (sync != null) Text(
                syncLine(sync), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onSearch != null) RoundButton(NorthstarIcons.Search, "Search tracks", onSearch)
        if (sync != null) { Spacer(Modifier.width(10.dp)); SyncButton(sync) { if (sync.label == null) explain = true else sync.onSync() } }
    }
}

/** The line below the title: folder and last sync. A problem has a row of its own ([SyncProblem]). */
internal fun syncLine(sync: SyncFolderUi): String = when {
    sync.busy -> "Syncing …"
    sync.label == null -> "No sync folder"
    sync.problem || sync.status == null -> sync.label
    else -> "${sync.label} · ${sync.status}"
}

/** As [RoundButton], the symbol in the accent color (folder chosen) or red (the last sync had a problem). */
@Composable
private fun SyncButton(sync: SyncFolderUi, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = !sync.busy, shape = CircleShape, color = Color.Transparent,
        modifier = Modifier.size(52.dp).depth(CircleShape, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.outlineVariant).framedOnFocus(CircleShape),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                NorthstarIcons.Sync, "Sync", Modifier.size(24.dp),
                tint = when {
                    sync.busy || sync.label == null -> MaterialTheme.colorScheme.onSurfaceVariant
                    sync.problem -> NorthstarColors.Danger
                    else -> MaterialTheme.colorScheme.primary
                },
            )
        }
    }
}

/** What went wrong with the sync folder; a tap picks the folder again. */
@Composable
internal fun SyncProblem(sync: SyncFolderUi) {
    val text = sync.status?.takeIf { sync.problem && !sync.busy } ?: return
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 44.dp).clip(shape)
            .background(NorthstarColors.Danger.copy(alpha = 0.14f)).border(1.dp, NorthstarColors.Danger.copy(alpha = 0.45f), shape)
            .clickable(role = Role.Button, onClickLabel = "Choose sync folder", onClick = sync.onChoose)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NorthstarIcons.Info, null, Modifier.size(20.dp), tint = NorthstarColors.Danger)
        Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Without a folder: what it is for, before the system's folder picker opens. */
@Composable
private fun SyncFolderDialog(onDismiss: () -> Unit, onChoose: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Sync folder") },
    text = { Text("Keeps tracks, POIs and recordings in step with e.g. Google Drive (via a sync app), and a file with your settings (incl. API key) for a reinstall") },
    confirmButton = { Button(onClick = onChoose, modifier = Modifier.height(48.dp)) { Text("Choose folder") } },
    dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text("Cancel") } },
)

/** The search field in place of the title; it takes the keyboard at once. ✕ and back close it ([onClose]). */
@Composable
internal fun GpxSearchHeader(query: String, onFocus: (Boolean) -> Unit, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(NorthstarIcons.Back, "Back", onClose)
        Spacer(Modifier.width(14.dp))
        Row(
            Modifier.weight(1f).height(52.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NorthstarIcons.Search, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                if (query.isEmpty()) Text("Search tracks", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BasicTextField(
                    query, onChange, singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { onFocus(it.isFocused) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                )
            }
            IconButton(onClick = onClose) { Icon(NorthstarIcons.Close, "Close search") }
        }
    }
}

/** Which tracks are listed ([filter] null = a short list without filter) and, on the right, their order. */
@Composable
internal fun FilterSortRow(filter: TrackFilter?, trackCount: Int, onFilter: (TrackFilter) -> Unit, sortByDate: Boolean, onSortByDate: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        val narrow = filter != null && maxWidth < NARROW_FILTER_ROW * LocalDensity.current.fontScale
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (filter != null) for (f in TrackFilter.entries) {
                    RaisedChip(if (f == TrackFilter.ALL) "${f.label} $trackCount" else f.label, filter == f, height = 40.dp) { onFilter(f) }
                }
            }
            SortButton(sortByDate, narrow) { onSortByDate(!sortByDate) }
        }
    }
}

/** Shows the order of the list, a tap changes to the other one; [narrow]: only the arrows. */
@Composable
private fun SortButton(byDate: Boolean, narrow: Boolean, onClick: () -> Unit) {
    val order = if (byDate) "Newest" else "Name"
    FilledTonalButton(onClick = onClick, modifier = Modifier.height(40.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
        Icon(NorthstarIcons.Swap, if (narrow) "Sorted by: $order" else "Sorted by", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        if (!narrow) { Spacer(Modifier.width(6.dp)); Text(order) }
    }
}
