package app.northstar.screen

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.download.DownloadHub
import app.northstar.download.DownloadRequest
import app.northstar.download.DownloadService
import app.northstar.download.Phase
import app.northstar.modules.Modules
import app.northstar.routing.RouteNavigator
import app.northstar.ui.mb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FOR_ROUTE = "for this route"

/**
 * Above the router buttons: the last route needs routing files that are not on the device (between two maps, or a map from
 * before they came with it) – one tap loads them, then the rider starts again.
 */
@Composable
internal fun MissingRoutingFiles() {
    val missing by RouteNavigator.missingFiles.collectAsState()
    val c = Modules.mapCompanion
    if (missing.isEmpty() || c == null) return
    val context = LocalContext.current
    val jobs by DownloadHub.jobs.collectAsState()
    val job = jobs.firstOrNull { (it.request as? DownloadRequest.Companion)?.names == missing }
    // Only a download seen running: an old finished one says nothing about files deleted since
    var running by remember(missing) { mutableStateOf(false) }
    LaunchedEffect(job?.phase) { if (job?.active == true) running = true else if (running && job?.phase == Phase.DONE) RouteNavigator.filesLoaded() }
    val size by produceState<Long?>(null, missing) { value = withContext(Dispatchers.IO) { missing.sumOf(c::estimateBytes) } }
    when {
        job?.active == true -> Text(
            "Downloading routing files … " + if (job.total > 0) "${job.done * 100 / job.total} %" else "",
            color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp),
        )
        else -> {
            Text(
                if (job?.phase == Phase.FAILED) "Download stopped: ${job.error}" else "Routing files for this route are missing.",
                color = Color(0xFFFFB300), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp),
            )
            PanelButton("Download routing files" + (size?.let { " · ${mb(it)}" } ?: ""), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                DownloadService.enqueue(context, DownloadRequest.Companion(c.title, FOR_ROUTE, missing))
            }
        }
    }
}
