package app.northstar.routing

import app.northstar.download.DownloadJob
import app.northstar.download.Phase
import app.northstar.download.bringing
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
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

/**
 * Returns when a download that brings the routing files [names] – running or still to come, for this route or with a map –
 * has finished; a failed one may be tried again.
 */
internal suspend fun awaitFiles(jobs: Flow<List<DownloadJob>>, names: List<String>) {
    while (true) {
        // First seen running: an old finished one says nothing about files deleted since
        val id = jobs.mapNotNull { list -> list.bringing(names)?.takeIf { it.active }?.id }.first()
        val end = jobs.map { list -> list.firstOrNull { it.id == id } }.first { it?.active != true }
        if (end?.phase == Phase.DONE) return
    }
}
