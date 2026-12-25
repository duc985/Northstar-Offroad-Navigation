package app.northstar.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.northstar.download.CompanionFiles
import app.northstar.download.DownloadJob
import app.northstar.download.DownloadRequest
import app.northstar.map.MapStorage
import app.northstar.modules.Modules
import app.northstar.ui.CompanionUi
import app.northstar.ui.mapTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The routing files of the installed maps, for the Maps and Download pages; null until read (or no module needs any). */
@Composable
internal fun rememberCompanionUi(maps: List<MapStorage.MapEntry>, jobs: List<DownloadJob>): CompanionUi? {
    val modules by Modules.enabled.collectAsState()
    val c = modules.firstNotNullOfOrNull { it.mapCompanion } ?: return null
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    // Not with every step of the progress, only when a file may have been finished
    val step = jobs.filter { it.request is DownloadRequest.Companion }.map { it.id to it.phase }
    val state by produceState<CompanionUi.State?>(null, c, maps, step, version) {
        value = withContext(Dispatchers.IO) {
            val perMap = maps.mapNotNull { m -> m.bounds?.let { mapTitle(m) to c.filesFor(mapTitle(m), it) } }
            val stored = c.stored().mapValues { it.value.bytes }
            CompanionUi.State(perMap, stored, (perMap.flatMap { it.second } + stored.keys).distinct().associateWith(c::estimateBytes))
        }
    }
    return state?.let { s ->
        CompanionUi(
            c.title, s,
            beforeDownload = { m, update -> withContext(Dispatchers.IO) { runCatching { CompanionFiles.beforeDownload(c, m, update) }.getOrNull() } },
            onDelete = { names -> scope.launch { withContext(Dispatchers.IO) { names.forEach(c::delete) }; version++ } },
        )
    }
}
