package app.northstar.ui

import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.northstar.download.DownloadRequest
import app.northstar.download.OverviewMaps
import app.northstar.download.Phase

/**
 * Overview map (OpenAndroMaps "Übersichtskarte"): the world as raster tiles for the low zoom levels – zooming far out
 * stays fast because the vector maps aren't rendered there. One at a time; a new one replaces the installed one.
 */
@Composable
internal fun OverviewMapCard(d: DownloadUi) {
    val installed = d.overview
    var confirm by remember { mutableStateOf(false) }
    val frame = rememberQuestionFrame(confirm) { confirm = false }
    Card {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text("World map (fast zooming out)", style = MaterialTheme.typography.titleMedium)
            Text(
                if (installed == null) "Pre-rendered world map for the low zoom levels – zooming far out gets much faster. Detail maps take over above its top zoom level."
                else "Installed: ${OverviewMaps.byFile(installed.name)?.title ?: installed.name} · ${mb(installed.length())}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OverviewMaps.CHOICES.forEach { c ->
            Divider()
            val job = d.job("overview:" + c.file)
            val partial = d.overviewPartials[c.file]
            val isInstalled = installed?.name.equals(c.file, ignoreCase = true)
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.bodyLarge)
                    Text("${mb(c.approxBytes)} · ${c.note}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    job != null && job.active -> Text(
                        if (job.phase == Phase.UNPACKING) "checking …" else if (job.total > 0) "${job.done * 100 / job.total} %" else "queued",
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                    )
                    isInstalled && confirm -> {
                        TextButton(onClick = { confirm = false }, modifier = Modifier.focusRequester(frame.no)) { Text("Cancel") }
                        DangerButton("Remove") { confirm = false; d.onRemoveOverview() }
                    }
                    isInstalled -> {
                        Text("Installed", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton(onClick = { confirm = true }, modifier = Modifier.focusRequester(frame.asked)) { Icon(NorthstarIcons.Delete, "Remove world map", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    partial != null -> FilledTonalButton(onClick = { d.onDownload(DownloadRequest.Overview(c)) }) { Text("Resume (${mb(partial)})") }
                    else -> FilledTonalButton(onClick = { d.onDownload(DownloadRequest.Overview(c)) }) { Text(if (installed == null) "Download" else "Switch") }
                }
            }
        }
        Text(
            "World maps (overview maps) by OpenAndroMaps (openandromaps.org) – raster tiles, ZL 8+ rendered from OAM maps with Elevate; backgrounds from Natural Earth, OpenTopoMap, OpenStreetMap, GIScience Heidelberg, GEBCO.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        )
    }
}
