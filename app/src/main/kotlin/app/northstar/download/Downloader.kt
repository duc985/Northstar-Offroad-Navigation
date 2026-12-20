package app.northstar.download

import app.northstar.core.dem.FileSource
import app.northstar.core.dem.GeoTiffDem
import app.northstar.core.dem.GeoTiffException
import app.northstar.core.download.DemTiles
import app.northstar.core.download.Usgs3dep
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** The rider cancelled this download: its partial file is not needed any more. */
class Cancelled : IOException("cancelled")

/** Android stopped the download service (time limit): the partial file is kept for "Resume". */
class Stopped : IOException("stopped")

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
    fun fetchResumable(url: String, file: File, expected: Long, progress: (done: Long, total: Long) -> Unit = { _, _ -> }) {
        // Exact version marker of the server file (ETag, else Last-Modified) next to the partial file
        val meta = File(file.path + ".version")
        var attempts = 0
        while (true) {
            check()
            val have = file.length().takeIf { file.exists() } ?: 0L
            if (expected > 0 && have == expected) return
            val c = open(url, have)
            // Continue only the same version: if the map changed on the server, it answers with the whole file
            val version = meta.takeIf { have > 0 && it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
            if (version != null) c.setRequestProperty("If-Range", version)
            var received = 0L
            val failure: IOException = try {
                val code = c.responseCode
                val append = code == 206
                require(code == 200 || code == 206) { "HTTP $code" }
                val total = if (append) have + c.contentLengthLong else c.contentLengthLong
                if (expected > 0 && total > 0) require(total == expected) { "the map changed on the server – open the download page again" }
                if (!append) (c.getHeaderField("ETag") ?: c.getHeaderField("Last-Modified"))?.let { meta.writeText(it) }
                c.inputStream.use { input ->
                    java.io.FileOutputStream(file, append).use { out ->
                        var done = if (append) have else 0L
                        copy(input, out) { n -> received += n; done += n; progress(done, total) }
                    }
                }
                if (expected <= 0 || file.length() == expected) { meta.delete(); return }
                IOException("connection ended early")
            } catch (e: IOException) {
                if (e is Cancelled || e is Stopped) throw e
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

    /**
     * Unpacks the map files from a downloaded ZIP into [mapsDir]. Each one must pass [verify] (a readable Mapsforge
     * map) before it replaces anything. Only the file name of an entry is used, never its path. Returns the names.
     */
    fun unpackMaps(zipFile: File, mapsDir: File, verify: (File) -> Unit): List<String> = ZipFile(zipFile).use { zip ->
        val entries = zip.entries().toList().filter { !it.isDirectory && it.name.endsWith(".map", ignoreCase = true) }
        require(entries.isNotEmpty()) { "no map in the archive" }
        entries.map { e ->
            check()
            val name = safeName(e.name.substringAfterLast('/'))
            require(e.size < 0 || freeBytes(mapsDir) > e.size + UNPACK_RESERVE) { "not enough free storage to unpack" }
            val tmp = File(mapsDir, "$name.tmp")
            try {
                zip.getInputStream(e).use { input -> tmp.outputStream().use { copy(input, it) } }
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
     * Returns false if the server has no data for it (e.g. open sea).
     */
    fun fetchTile(tile: String, dir: File): Boolean {
        val c = open(DemTiles.url(tile), 0)
        try {
            val code = c.responseCode
            if (code == 404 || code == 403) return false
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
                if (size !in DemTiles.HGT_SIZES) throw IOException("tile $tile has an unexpected size")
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
            val c = open(url, 0)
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
        const val MAX_ATTEMPTS = 5
        const val RETRY_PAUSE_MS = 3_000L
        private const val BLOCK = 256 * 1024
        /** Free space kept when unpacking. */
        const val UNPACK_RESERVE = 50_000_000L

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
