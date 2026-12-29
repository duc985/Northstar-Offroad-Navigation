package app.northstar.core.download

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection

/** A download ended on purpose, not by a broken connection: no further attempts. */
open class DownloadEnded(message: String) : IOException(message)

/**
 * Downloads one large file and continues a partial one – after a broken connection, and later on ("Resume"). Used for
 * the maps and the routing files.
 */
class ResumableFetch(
    /** Opens an HTTP connection, continuing at the given byte (`Range`). */
    private val open: (url: String, fromByte: Long) -> HttpURLConnection,
    /** Called with every block; throws [DownloadEnded] when the transfer has to end. */
    private val check: () -> Unit = {},
    /** Pause before another attempt after a broken connection (ms). */
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    /**
     * Downloads [url] into [file], continuing a partial file; checks the expected size ([expected] ≤ 0: unknown).
     * [progress] gets bytes done and total.
     */
    fun fetch(url: String, file: File, expected: Long, progress: (done: Long, total: Long) -> Unit = { _, _ -> }) {
        // Exact version marker of the server file (ETag, else Last-Modified) next to the partial file
        val meta = File(file.path + VERSION)
        var attempts = 0
        while (true) {
            check()
            val have = file.length().takeIf { file.exists() } ?: 0L
            if (expected > 0 && have == expected) return
            val c = open(url, have)
            // Continue only the same version: if the file changed on the server, it answers with the whole file
            val version = meta.takeIf { have > 0 && it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
            if (version != null) c.setRequestProperty("If-Range", version)
            var received = 0L
            val failure: IOException = try {
                val code = c.responseCode
                val append = code == 206
                // The server is busy or has a hiccup: worth another attempt, unlike "not found"
                if (busy(code)) throw IOException("HTTP $code")
                require(code == 200 || code == 206) { "HTTP $code" }
                val total = if (append) have + c.contentLengthLong else c.contentLengthLong
                if (expected > 0 && total > 0) require(total == expected) { "the map changed on the server – open the download page again" }
                if (!append) (c.getHeaderField("ETag") ?: c.getHeaderField("Last-Modified"))?.let { meta.writeText(it) }
                c.inputStream.use { input ->
                    FileOutputStream(file, append).use { out ->
                        var done = if (append) have else 0L
                        val buf = ByteArray(BLOCK)
                        while (true) {
                            check()
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n)
                            received += n; done += n; progress(done, total)
                        }
                    }
                }
                if (expected <= 0 || file.length() == expected) { meta.delete(); return }
                IOException("connection ended early")
            } catch (e: DownloadEnded) {
                throw e
            } catch (e: IOException) {
                e
            } finally {
                c.disconnect()
            }
            // Broken off: try again from where it broke. Only attempts that brought nothing count – a weak
            // connection that breaks now and then still gets there, a dead one gives up.
            attempts = if (received > 0) 0 else attempts + 1
            if (attempts > MAX_ATTEMPTS) throw failure
            sleep(RETRY_PAUSE_MS * attempts.coerceAtLeast(1))
        }
    }

    companion object {
        /** Suffix of the version marker beside a partial file. */
        const val VERSION = ".version"
        /** An answer that may be gone in a moment: server error, time-out, too many requests. */
        fun busy(code: Int) = code >= 500 || code == 408 || code == 429

        const val MAX_ATTEMPTS = 5
        const val RETRY_PAUSE_MS = 3_000L
        private const val BLOCK = 256 * 1024
    }
}
