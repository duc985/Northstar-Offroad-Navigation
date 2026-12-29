package app.northstar.screen

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.download.DownloadHub
import app.northstar.download.DownloadRequest
import app.northstar.download.DownloadService
import app.northstar.download.Phase
import app.northstar.download.bringing
import app.northstar.modules.Modules
import app.northstar.routing.RouteGoal
import app.northstar.routing.RouteNavigator
import app.northstar.ui.mb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Above the router buttons for [goal]: the last route there needs routing files that are not on the device (between two maps, or a map from
 * before they came with it) – one tap loads them, then the route is computed ([RouteNavigator]). [onLater]: hides it, where it
 * would stay on the map otherwise.
 */
@Composable
internal fun MissingRoutingFiles(goal: RouteGoal, onLater: (() -> Unit)? = null) {
    val last by RouteNavigator.missingFiles.collectAsState()
    // Another destination may need none of them
    val missing = last?.takeIf { it.goal.isSame(goal) }?.names.orEmpty()
    val c = Modules.mapCompanion
    if (missing.isEmpty() || c == null) return
    val context = LocalContext.current
    val jobs by DownloadHub.jobs.collectAsState()
    val job = jobs.bringing(missing)
    val size by produceState<Long?>(null, missing) { value = withContext(Dispatchers.IO) { missing.sumOf(c::estimateBytes) } }
    when {
        job?.active == true -> Text(
            "Downloading routing files … " + if (job.total > 0) "${job.done * 100 / job.total}\u00A0%" else "",
            color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp),
        )
        else -> {
            Text(
                if (job?.phase == Phase.FAILED) "Download stopped: ${job.error}" else "Routing files for this route are missing" + (size?.let { ": ${mb(it)}" } ?: "."),
                color = Color(0xFFFFB300), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp),
            )
            PanelButton("Download routing files", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                DownloadService.enqueue(context, DownloadRequest.Companion(c.title, DownloadRequest.Companion.FOR_ROUTE, missing))
            }
            onLater?.let { PanelButton("Not now", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, onClick = it) }
        }
    }
}
