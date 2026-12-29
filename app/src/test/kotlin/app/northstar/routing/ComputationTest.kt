package app.northstar.routing

import app.northstar.core.route.RoutingException
import app.northstar.download.DownloadJob
import app.northstar.download.DownloadRequest
import app.northstar.download.Phase
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class) // runCurrent
class ComputationTest {
    /** What [runRouter] ends with when the router fails; [cancel]: the rider stopped it before. */
    private fun outcome(cancel: Boolean): Throwable? = runBlocking {
        val started = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        var end: Throwable? = null
        val job = launch(Dispatchers.Default) {
            try {
                runRouter { started.countDown(); stopped.await(); throw RoutingException("operation killed", tooFar = true) }
            } catch (e: Throwable) {
                end = e
            }
        }
        started.await()
        if (cancel) job.cancel()
        stopped.countDown()
        job.join()
        end
    }

    @Test
    fun `a router stopped by the rider reports no error`() = assertTrue(outcome(cancel = true) is CancellationException)

    @Test
    fun `a router that gave up says so`() = assertTrue((outcome(cancel = false) as RoutingException).tooFar)

    @Test
    fun `the route waits for its own files, also after a failed try`() = runTest {
        val names = listOf("E5_N50.rd5")
        fun job(phase: Phase, files: List<String> = names) = DownloadJob(DownloadRequest.Companion("Routing files", "for this route", files), phase)
        val jobs = MutableStateFlow(listOf(job(Phase.DONE))) // from an earlier route, the file was deleted since
        var loaded = false
        launch { awaitFiles(jobs, names, old = setOf(job(Phase.DONE).id)); loaded = true }
        val steps = listOf(
            job(Phase.DOWNLOADING, listOf("E0_N50.rd5")), job(Phase.DONE, listOf("E0_N50.rd5")), job(Phase.QUEUED),
            job(Phase.DOWNLOADING), job(Phase.FAILED), job(Phase.DOWNLOADING),
        )
        for (s in steps) { jobs.value = listOf(s); runCurrent(); assertFalse(loaded, "$s") }
        jobs.value = listOf(job(Phase.DONE)); runCurrent()
        assertEquals(true, loaded)
    }
}
