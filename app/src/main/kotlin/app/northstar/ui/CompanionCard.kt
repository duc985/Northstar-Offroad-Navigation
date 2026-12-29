package app.northstar.ui

import androidx.compose.ui.focus.focusRequester
import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.northstar.core.download.CatalogMap
import app.northstar.download.CompanionFiles
import app.northstar.download.DownloadRequest
import app.northstar.map.MapStorage
import app.northstar.map.TerrainUsage

/** The files that come with the maps (routing files): what is there and what can be done with them. */
class CompanionUi(
    val title: String,
    val state: State,
    /** Asks the server for the area of a map: what it brings along; null = not known before the download. */
    val beforeDownload: suspend (CatalogMap, update: Boolean) -> CompanionFiles.Due?,
    val onDelete: (Set<String>) -> Unit,
) {
    /** [perMap]: map title → files of its area; [stored]: file → bytes on the device; [estimates]: file → download size. */
    class State(val perMap: List<Pair<String, List<String>>>, val stored: Map<String, Long>, private val estimates: Map<String, Long>) {
        val needed = perMap.flatMap { it.second }.distinct()
        val missing = needed.filter { it !in stored }
        fun estimate(names: Collection<String>) = names.sumOf { estimates[it] ?: 0L }
    }
}

/** Job name of "Download routing files for all maps". */
private const val ALL_MAPS = "all maps"

/** Asked before a map is loaded: its size, the routing files that come with it (can be left out) and the total. */
@Composable
internal fun MapDownloadDialog(m: CatalogMap, d: DownloadUi, update: Boolean, loaded: Long, onDismiss: () -> Unit) {
    val c = d.companion
    var with by remember(m.url) { mutableStateOf(true) }
    var asked by remember(m.url) { mutableStateOf(false) }
    val due by produceState<CompanionFiles.Due?>(null, m.url) { value = c?.beforeDownload?.invoke(m, update); asked = true }
    val context = LocalContext.current
    val free = remember { runCatching { StatFs(context.getExternalFilesDir(null)!!.path).availableBytes }.getOrNull() }
    val map = (m.sizeBytes - loaded).coerceAtLeast(0)
    val files = due
    val nothingToAdd = asked && files != null && files.names.isEmpty()
    val total = map + if (with && files != null) files.bytes else 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(m.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Map: ${mb(map)}", style = MaterialTheme.typography.bodyLarge)
                if (c != null) when {
                    nothingToAdd -> Text("${c.title}: already on this device", style = MaterialTheme.typography.bodyLarge)
                    else -> ToggleTile(
                        NorthstarIcons.Route, c.title,
                        "For offline routing · " + when { files != null -> mb(files.bytes); asked -> "size shown after the map"; else -> "reading the size …" },
                        with, Modifier.fillMaxWidth(),
                    ) { with = it }
                }
                Text("Together ${mb(total)}" + (free?.let { " · ${mb(it)} free" } ?: ""), style = MaterialTheme.typography.titleMedium)
            }
        },
        confirmButton = { Button(onClick = { onDismiss(); d.onDownload(DownloadRequest.OamMap(m, companions = with)) }) { Text("Download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Section of "Maps & terrain": the routing files of every installed map, and the ones no map uses any more. */
@Composable
internal fun CompanionSection(maps: List<MapStorage.MapEntry>, c: CompanionUi, d: DownloadUi) {
    val s = c.state
    if (s.needed.isEmpty() && s.stored.isEmpty()) return
    val note = MaterialTheme.colorScheme.onSurfaceVariant
    val what = c.title.lowercase()
    val usage = remember(maps, s) { TerrainUsage(s.perMap, s.stored) }
    val jobs = d.jobs.filter { it.active && it.request is DownloadRequest.Companion }
    SectionTitle("Offline routing")
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val job = jobs.firstOrNull()
            when {
                job != null -> {
                    Text(if (job.total > 0) "Downloading $what: ${mb(job.done)} of ${mb(job.total)}" else "Waiting for the download …", style = MaterialTheme.typography.bodyMedium)
                    if (job.total > 0) LinearProgressIndicator({ (job.done.toFloat() / job.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                s.missing.isNotEmpty() -> Button(
                    onClick = { d.onDownload(DownloadRequest.Companion(c.title, ALL_MAPS, s.missing)) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text("Download $what for all maps · ${mb(s.estimate(s.missing))}") }
                s.needed.isNotEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("✓ All maps have $what", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { d.onDownload(DownloadRequest.Companion(c.title, ALL_MAPS, s.needed)) }) { Text("Update · ${mb(s.estimate(s.needed))}") }
                }
            }
            Text("From brouter.de, made from OpenStreetMap. Maps next to each other share files.", style = MaterialTheme.typography.bodySmall, color = note)
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            for (u in usage.perMap) Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(u.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    when (u.have) { 0 -> "not downloaded"; u.needed -> "✓ ${mb(u.bytes)}"; else -> "${u.have} of ${u.needed} files · ${mb(u.bytes)}" },
                    style = MaterialTheme.typography.bodySmall, color = if (u.have == u.needed) MaterialTheme.colorScheme.primary else note,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            // Not while files for a route or a new map are on their way
            if (usage.unused.isNotEmpty() && jobs.isEmpty()) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Not used by any map", style = MaterialTheme.typography.bodyMedium)
                    Text("${plural(usage.unused.size, "file")} · ${mb(usage.unused.values.sum())}", style = MaterialTheme.typography.bodySmall, color = note)
                }
                var confirm by remember { mutableStateOf(false) }
                val frame = rememberQuestionFrame(confirm) { confirm = false }
                if (confirm) DangerButton("Delete", Modifier.focusRequester(frame.no)) { confirm = false; c.onDelete(usage.unused.keys) }
                else IconButton(onClick = { confirm = true }, modifier = Modifier.focusRequester(frame.asked)) { Icon(NorthstarIcons.Delete, "Delete routing files", tint = note) }
            }
        }
    }
}
