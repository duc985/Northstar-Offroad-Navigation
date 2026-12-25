package app.northstar.routing

import app.northstar.download.DownloadJob
import app.northstar.download.DownloadRequest
import app.northstar.download.Phase
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Runs the blocking [block] of a router. A router that is stopped by the rider fails like one that gave up by itself:
 * whatever it says after the cancellation is dropped, so the rider reads no error for their own tap.
 */
internal suspend fun <T> runRouter(context: CoroutineContext = Dispatchers.IO, block: () -> T): T = withContext(context) {
    try {
        block()
    } catch (e: Exception) {
        ensureActive()
        throw e
    }
}

/** Returns when a download of the routing files [names] that is running or still to come has finished; a failed one may be tried again. */
internal suspend fun awaitFiles(jobs: Flow<List<DownloadJob>>, names: List<String>) {
    fun List<DownloadJob>.mine() = firstOrNull { (it.request as? DownloadRequest.Companion)?.names == names }
    // First seen running: an old finished one says nothing about files deleted since
    jobs.first { it.mine()?.active == true }
    jobs.first { it.mine()?.phase == Phase.DONE }
}
