package app.northstar.brouter

import android.content.Context
import app.northstar.core.download.DownloadEnded
import app.northstar.core.download.ResumableFetch
import app.northstar.core.route.RoutingTiles
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A routing file on the device. */
internal data class Segment(val name: String, val bytes: Long, val downloadedMs: Long)

/**
 * The routing files in [dir], downloaded from brouter.de when the rider asks. A file counts only after [verify] (all its
 * checksums); until then it lies beside it as `.part` and a later try continues it. All functions block.
 */
internal class SegmentStore(
    private val dir: File,
    private val verify: (File) -> String?,
    private val open: (url: String, fromByte: Long) -> HttpURLConnection = ::connect,
    private val freeBytes: () -> Long = { dir.usableSpace },
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    fun list(): List<Segment> = dir.listFiles().orEmpty()
        .filter { it.name.endsWith(SUFFIX) && RoutingTiles.isName(it.name.removeSuffix(SUFFIX)) }
        .map { Segment(it.name.removeSuffix(SUFFIX), it.length(), it.lastModified()) }.sortedBy { it.name }

    /** Downloads [name], also over an older one, which stays usable until then. [check] throws to stop. */
    fun download(name: String, check: () -> Unit, progress: (percent: Int) -> Unit) {
        require(RoutingTiles.isName(name)) { "bad name" }
        dir.mkdirs()
        val part = File(dir, "$name$SUFFIX$PART")
        // The app ended between the last byte and the check: the server has nothing left to continue
        val fetch = ResumableFetch(open, check, sleep)
        var last = -1
        val report = { done: Long, total: Long ->
            if (total > MAX_BYTES || done > MAX_BYTES) throw DownloadEnded("larger than a routing file can be")
            if (last < 0 && freeBytes() < total - done + RESERVE) throw DownloadEnded("not enough free storage")
            val percent = if (total > 0) (done * 100 / total).toInt() else 0
            if (percent != last) { last = percent; progress(percent) }
        }
        try {
            fetch.fetch(BASE + name + SUFFIX, part, 0, report)
        } catch (e: IllegalArgumentException) {
            if (e.message != "HTTP 416") throw IOException(if (e.message == "HTTP 404") "the server has no such file" else e.message)
            discard(part)
            fetch.fetch(BASE + name + SUFFIX, part, 0, report)
        }
        verify(part)?.let { discard(part); throw IOException("the download is damaged ($it)") }
        if (!part.renameTo(File(dir, name + SUFFIX))) throw IOException("cannot write $name")
    }

    fun delete(name: String) {
        if (!RoutingTiles.isName(name)) return
        File(dir, name + SUFFIX).delete()
        discardPartial(name)
    }

    /** The rider stopped the download: nothing hidden stays on the storage. */
    fun discardPartial(name: String) = discard(File(dir, "$name$SUFFIX$PART"))

    private fun discard(part: File) { part.delete(); File(part.path + ResumableFetch.VERSION).delete() }

    companion object {
        const val BASE = "https://brouter.de/brouter/segments4/"
        private const val SUFFIX = ".rd5"
        private const val PART = ".part"
        private const val MAX_BYTES = 2_000_000_000L
        private const val RESERVE = 100_000_000L

        fun dir(c: Context) = File(c.getExternalFilesDir(null) ?: c.filesDir, "brouter")

        private fun connect(url: String, fromByte: Long) = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000; readTimeout = 60_000
            instanceFollowRedirects = false // the files are right there; nothing may lead to another server
            setRequestProperty("User-Agent", "Northstar-Navigator")
            if (fromByte > 0) setRequestProperty("Range", "bytes=$fromByte-")
        }
    }
}
