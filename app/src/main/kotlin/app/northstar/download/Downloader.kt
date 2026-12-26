package app.northstar.download

import app.northstar.core.dem.FileSource
import app.northstar.core.dem.GeoTiffDem
import app.northstar.core.dem.GeoTiffException
import app.northstar.core.download.DemTiles
import app.northstar.core.download.DownloadEnded
import app.northstar.core.download.ResumableFetch
import app.northstar.core.download.Usgs3dep
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** The rider cancelled this download: its partial file is not needed any more. */
class Cancelled : DownloadEnded("cancelled")

/** Not enough free storage to unpack: the complete download is kept, "Resume" unpacks it once there is space. */
class NoStorage : IOException("not enough free storage to unpack – free some, then tap Resume")

/** Android stopped the download service (time limit): the partial file is kept for "Resume". */
class Stopped : DownloadEnded("stopped")

/**
 * The transfer part of [DownloadService], without Android: resumable map downloads, unpacking and elevation tiles.
 * Everything blocking checks [check] with every block, so a cancel or a stop takes effect at once.
 */
class Downloader(
    /** Opens an HTTP connection, continuing at the given byte (see [Http.open]). */
    private val open: (url: String, fromByte: Long) -> HttpURLConnection = Http::open,
    /** Throws [Cancelled] or [Stopped] when the transfer has to end. */
    private val check: () -> Unit = {},
    /** Pause before another attempt after a broken connection (ms). */
    private val sleep: (Long) -> Unit = Thread::sleep,
    /** Free bytes on the storage holding the file (Android: StatFs). */
    private val freeBytes: (File) -> Long,
) {
    /**
     * Downloads [url] into [file], continuing a partial file; checks the expected size ([expected] ≤ 0: unknown).
     * [progress] gets bytes done and total.
     */
    fun fetchResumable(url: String, file: File, expected: Long, progress: (done: Long, total: Long) -> Unit = { _, _ -> }) =
        ResumableFetch(open, check, sleep).fetch(url, file, expected, progress)

    /**
     * Unpacks the map files from a downloaded ZIP into [mapsDir]. Each one must pass [verify] (a readable Mapsforge
     * map) before it replaces anything. Only the file name of an entry is used, never its path.
     * An archive can lie about its sizes: what it really unpacks to is limited ([MAX_RATIO]) and never fills the
     * storage ([NoStorage]); damaged entries are found by their checksum (ZipFile doesn't compare it). Returns the names.
     */
    fun unpackMaps(zipFile: File, mapsDir: File, verify: (File) -> Unit): List<String> = ZipFile(zipFile).use { zip ->
        val entries = zip.entries().toList().filter { !it.isDirectory && it.name.endsWith(".map", ignoreCase = true) }
        require(entries.isNotEmpty()) { "no map in the archive" }
        var left = maxOf(zipFile.length() * MAX_RATIO, MIN_UNPACK_LIMIT)
        entries.map { e ->
            check()
            val name = safeName(e.name.substringAfterLast('/'))
            if (e.size >= 0 && freeBytes(mapsDir) <= e.size + UNPACK_RESERVE) throw NoStorage()
            val tmp = File(mapsDir, "$name.tmp")
            try {
                val crc = CRC32()
                var size = 0L
                var sinceFreeCheck = 0L
                zip.getInputStream(e).use { input ->
                    CheckedOutputStream(tmp.outputStream(), crc).use { out ->
                        copy(input, out) { n ->
                            size += n; left -= n; sinceFreeCheck += n
                            if (left < 0) throw IOException("the archive unpacks to far more than a map")
                            if (sinceFreeCheck >= FREE_CHECK_BYTES) {
                                sinceFreeCheck = 0
                                if (freeBytes(mapsDir) < UNPACK_RESERVE) throw NoStorage()
                            }
                        }
                    }
                }
                if (e.size >= 0 && size != e.size || e.crc >= 0 && crc.value != e.crc) throw IOException("the download is damaged")
                try { verify(tmp) } catch (x: Exception) { throw IOException("downloaded map is not readable", x) }
                val target = File(mapsDir, name)
                if (!tmp.renameTo(target)) throw IOException("cannot store $name")
            } finally {
                tmp.delete()
            }
            name
        }
    }

    /**
     * One elevation tile: .hgt.gz from the server → checked → stored as `<tile>.zip` (Mapsforge reads zipped hgt).
     * Returns false if the server has no data for it. A busy server or a broken connection is tried again.
     */
    fun fetchTile(tile: String, dir: File): Boolean = retrying { fetchTileOnce(tile, dir) }

    /** Runs [attempt] again after a failure of the server or the connection, a few times with growing pauses. */
    private fun <T> retrying(attempt: () -> T): T {
        var attempts = 0
        while (true) {
            check()
            try {
                return attempt()
            } catch (e: DownloadEnded) {
                throw e
            } catch (e: IOException) {
                if (++attempts > ResumableFetch.MAX_ATTEMPTS) throw e
                sleep(ResumableFetch.RETRY_PAUSE_MS * attempts)
            }
        }
    }

    /** Exact size of the file at [url] in bytes, from the server. */
    fun sizeOf(url: String): Long = retrying {
        open(url, 0).run {
            try {
                requestMethod = "HEAD"
                if (ResumableFetch.busy(responseCode)) throw IOException("HTTP $responseCode")
                require(responseCode == 200) { "HTTP $responseCode" }
                contentLengthLong
            } finally { disconnect() }
        }
    }

    /** Opens [url] and waits for the answer; a busy server or a failed connection is tried again. */
    private fun openAnswered(url: String): HttpURLConnection = retrying {
        val c = open(url, 0)
        try {
            if (ResumableFetch.busy(c.responseCode)) throw IOException("HTTP ${c.responseCode}")
        } catch (e: IOException) {
            c.disconnect(); throw e
        }
        c
    }

    private fun fetchTileOnce(tile: String, dir: File): Boolean {
        val c = open(DemTiles.url(tile), 0)
        try {
            val code = c.responseCode
            if (code == 404 || code == 403) return false
            if (ResumableFetch.busy(code)) throw IOException("HTTP $code")
            require(code == 200) { "HTTP $code" }
            val tmp = File(dir, "$tile.zip.tmp")
            try {
                var size = 0L
                GZIPInputStream(c.inputStream.buffered()).use { input ->
                    ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                        zip.putNextEntry(ZipEntry("$tile.hgt"))
                        copy(input, zip) { n ->
                            size += n
                            require(size <= DemTiles.HGT_SIZES.max()) { "tile $tile too large" }
                        }
                        zip.closeEntry()
                    }
                }
                if (size !in DemTiles.HGT_SIZES) throw DownloadEnded("tile $tile has an unexpected size") // the same again, no use in another attempt
                if (!tmp.renameTo(File(dir, "$tile.zip"))) throw IOException("cannot store $tile")
            } finally {
                tmp.delete()
            }
            return true
        } finally {
            c.disconnect()
        }
    }

    /**
     * One US tile from USGS 3DEP: GeoTIFF from the server → converted to an SRTM-style .hgt → stored as
     * `usgs/<tile>.zip` in [dir], replacing the SRTM tile. Returns false if 3DEP has no (usable) data for it: then
     * `usgs/<tile>.none` remembers that and the SRTM tile is used.
     */
    fun fetchUsgsTile(tile: String, dir: File): Boolean {
        val (south, west) = requireNotNull(Usgs3dep.corner(tile)) { "bad tile name $tile" }
        val usgsDir = File(dir, USGS_DIR).apply { mkdirs() }
        val part = File(usgsDir, "$tile.tif.part")
        val tmp = File(usgsDir, "$tile.zip.tmp")
        val url = Usgs3dep.url(tile)
        try {
            part.delete()
            val c = openAnswered(url)
            var total = -1L
            try {
                val code = c.responseCode
                if (code == 404 || code == 403) return noUsgs(usgsDir, tile)
                require(code == 200) { "HTTP $code" }
                total = c.contentLengthLong
                if (total > Usgs3dep.MAX_BYTES) throw IOException("3DEP tile $tile too large")
                require(freeBytes(usgsDir) > total.coerceAtLeast(Usgs3dep.MAX_BYTES / 2) + USGS_RESERVE) { "not enough free storage" }
                (c.getHeaderField("ETag") ?: c.getHeaderField("Last-Modified"))?.let { File(part.path + ".version").writeText(it) }
                try {
                    c.inputStream.use { input ->
                        part.outputStream().use { out ->
                            var size = 0L
                            copy(input, out) { n -> size += n; if (size > Usgs3dep.MAX_BYTES) throw IOException("3DEP tile $tile too large") }
                        }
                    }
                } catch (e: IOException) {
                    // Broken off: continue below where it broke (only with a known size)
                    if (e is Cancelled || e is Stopped || total <= 0 || part.length() > Usgs3dep.MAX_BYTES) throw e
                }
            } finally {
                c.disconnect()
            }
            if (total > 0 && part.length() != total) fetchResumable(url, part, total)
            check()
            val share = try {
                FileSource(part).use { src ->
                    val dem = GeoTiffDem.open(src)
                    ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                        zip.putNextEntry(ZipEntry("$tile.hgt"))
                        val s = dem.toHgt(south, west, zip, check = check)
                        zip.closeEntry()
                        s
                    }
                }
            } catch (e: GeoTiffException) {
                return noUsgs(usgsDir, tile) // a file this reader can't use: SRTM instead, no endless retries
            }
            if (share < USGS_MIN_SHARE) return noUsgs(usgsDir, tile)
            if (!tmp.renameTo(File(usgsDir, "$tile.zip"))) throw IOException("cannot store $tile")
            File(dir, "$tile.zip").delete() // the SRTM tile of the same name: Mapsforge would pick either
            File(usgsDir, "$tile$NO_USGS").delete()
            return true
        } finally {
            tmp.delete(); part.delete(); File(part.path + ".version").delete()
        }
    }

    private fun noUsgs(usgsDir: File, tile: String): Boolean {
        File(usgsDir, "$tile$NO_USGS").writeText("")
        return false
    }

    /** Copies block by block, checking [check] before each block. */
    private fun copy(input: InputStream, out: OutputStream, onBlock: (Int) -> Unit = {}) {
        val buf = ByteArray(BLOCK)
        while (true) {
            check()
            val n = input.read(buf); if (n < 0) break
            out.write(buf, 0, n)
            onBlock(n)
        }
    }

    companion object {
        private const val BLOCK = 256 * 1024
        /** Free space kept when unpacking. */
        const val UNPACK_RESERVE = 50_000_000L
        /** Unpacked size at most this many times the archive's (maps: up to 1.41). */
        const val MAX_RATIO = 5L
        /** Small archives may always unpack to this much. */
        const val MIN_UNPACK_LIMIT = 20_000_000L
        /** Free storage is looked at again each time this much was written. */
        private const val FREE_CHECK_BYTES = 16_000_000L

        /**
         * Whether the complete download stays after unpacking failed with [e]: yes if only the storage or the time was
         * missing ("Resume" unpacks it without loading it again), no if it is damaged or was cancelled.
         */
        fun keepsDownload(e: Exception): Boolean = e is NoStorage || e is Stopped

        /**
         * Free bytes needed to load the rest of a ZIP of [size] bytes ([loaded] are there) and unpack it: both are there
         * at the same time, and a map is up to 1.41× its ZIP (Finland).
         */
        fun neededBytes(size: Long, loaded: Long): Long = (size - loaded) + (size * 1.5).toLong()

        /** Subfolder for 3DEP tiles and the marker of a tile without 3DEP data (as in [app.northstar.map.Terrain]). */
        const val USGS_DIR = "usgs"
        const val NO_USGS = ".none"
        /** Free space kept besides a 3DEP download (the converted tile, up to ~25 MB, is written next to it). */
        const val USGS_RESERVE = 80_000_000L
        /** Share of points with data below which a 3DEP tile is not used (SRTM instead). */
        const val USGS_MIN_SHARE = 0.9

        /** A file name from a URL or archive, reduced to safe characters. */
        fun safeName(name: String) = name.replace(Regex("[^A-Za-z0-9._()+-]"), "_")
    }
}
