package app.northstar.download

import app.northstar.core.download.CatalogMap
import app.northstar.core.download.MapZipHeader
import app.northstar.module.CompanionFile
import app.northstar.module.MapCompanion
import java.io.InputStream

/** The files that are loaded together with a map ([MapCompanion]: the routing files). Everything here blocks. */
object CompanionFiles {
    /** What to load for a map: what is missing, and – when the map is updated – what is older than its new version. */
    fun due(needed: List<String>, stored: Map<String, CompanionFile>, newerThanMs: Long? = null): List<String> =
        needed.filter { name -> stored[name].let { it == null || newerThanMs != null && it.downloadedMs < newerThanMs } }

    /** What a map from the catalog brings along: the files still to load and their approximate size. */
    data class Due(val names: List<String>, val bytes: Long)

    /** Before the download: the map's area is read from the first kilobytes of its ZIP. Null = not known yet. */
    fun beforeDownload(
        c: MapCompanion, m: CatalogMap, update: Boolean, readStart: (url: String, bytes: Int) -> ByteArray = ::startOf,
    ): Due? {
        val bounds = MapZipHeader.bounds(readStart(m.url, MapZipHeader.BYTES)) ?: return null
        val names = due(c.filesFor(m.name, bounds), c.stored(), m.modifiedMs.takeIf { update })
        return Due(names, names.sumOf(c::estimateBytes))
    }

    private fun startOf(url: String, bytes: Int): ByteArray {
        val c = Http.open(url).apply { setRequestProperty("Range", "bytes=0-${bytes - 1}") }
        try {
            check(c.responseCode in 200..206) { "HTTP ${c.responseCode}" }
            return c.inputStream.use { atMost(it, bytes) }
        } finally {
            c.disconnect()
        }
    }

    /** A server without range support sends the whole file: only the start of it is read. */
    private fun atMost(input: InputStream, bytes: Int): ByteArray {
        val out = ByteArray(bytes); var n = 0
        while (n < bytes) { val got = input.read(out, n, bytes - n); if (got < 0) break; n += got }
        return out.copyOf(n)
    }
}
