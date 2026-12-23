package app.northstar.overlays

import app.northstar.core.overlay.OverlayCatalog
import app.northstar.core.overlay.OverlayManifest
import app.northstar.core.overlay.OverlayPack
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * The list of packs and the downloaded packs in [dir]. The app brings the list of its release ([bundled]); a newer one is
 * loaded together with a pack or an update. Only what the rider asks for is downloaded: [open] gets a file of the
 * public repository. Everything from there is checked before it is used (list: [OverlayManifest]; pack: size and
 * SHA-256 of the list). All functions block.
 */
internal class PackStore(private val dir: File, private val bundled: () -> String, private val open: (path: String) -> InputStream) {
    private val saved = File(dir, "manifest.json")

    /** The newer one of the saved and the app's own list: after an app update that can be the app's. */
    fun catalog(): OverlayCatalog {
        val own = OverlayManifest.parse(bundled())
        val loaded = runCatching { OverlayManifest.parse(saved.readText()) }.getOrNull() ?: return own
        return if (loaded.updated >= own.updated) loaded else own
    }

    /** Loads the current list. An older one than already known (a stale cache on the way) is not taken. */
    fun refresh(): OverlayCatalog {
        val text = open("manifest.json").use { input ->
            val out = ByteArrayOutputStream()
            copy(input, MAX_MANIFEST_BYTES) { buf, n -> out.write(buf, 0, n) }
            out.toString("UTF-8")
        }
        val new = OverlayManifest.parse(text); val known = catalog()
        if (new.updated < known.updated) return known
        write(saved) { it.writeText(text) }
        return new
    }

    /** The downloaded file: the current one, else an older one ([isCurrent] tells); null = not downloaded. */
    fun file(pack: OverlayPack): File? = current(pack).takeIf { it.length() == pack.bytes } ?: files(pack.key).firstOrNull()

    fun isCurrent(pack: OverlayPack): Boolean = current(pack).length() == pack.bytes

    /** Downloads [pack] and removes its older files. [progress] gets the percentage and may throw to stop. */
    fun download(pack: OverlayPack, progress: (Int) -> Unit) {
        val md = MessageDigest.getInstance("SHA-256")
        write(current(pack)) { part ->
            var size = 0L; var percent = -1
            open("packs/${name(pack)}").use { input ->
                part.outputStream().use { out ->
                    copy(input, pack.bytes) { buf, n ->
                        md.update(buf, 0, n); out.write(buf, 0, n); size += n
                        (size * 100 / pack.bytes).toInt().let { if (it != percent) { percent = it; progress(it) } }
                    }
                }
            }
            val sha = md.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            if (size != pack.bytes || sha != pack.sha256) throw IOException("the download is damaged")
        }
        files(pack.key).forEach { if (it.name != name(pack)) it.delete() }
    }

    fun delete(key: String) = files(key).forEach { it.delete() }

    fun bytes(key: String): Long = files(key).sumOf { it.length() }

    // The checksum is part of the name: a newer pack never meets the old file
    private fun name(pack: OverlayPack) = "${pack.key}-${pack.sha256.take(12)}.mbtiles"
    private fun current(pack: OverlayPack) = File(dir, name(pack))
    private fun files(key: String): List<File> {
        val mine = Regex(Regex.escape(key) + "-[0-9a-f]{12}\\.mbtiles")
        return dir.listFiles { f -> mine.matches(f.name) }.orEmpty().toList()
    }

    /** Written beside and renamed when complete. */
    private fun write(file: File, content: (File) -> Unit) {
        dir.mkdirs()
        val part = File(dir, file.name + ".part")
        try {
            content(part)
            if (!part.renameTo(file)) throw IOException("cannot write ${file.name}")
        } finally {
            part.delete()
        }
    }

    private fun copy(input: InputStream, max: Long, sink: (ByteArray, Int) -> Unit) {
        val buf = ByteArray(64 * 1024); var size = 0L
        while (true) {
            val n = input.read(buf); if (n < 0) break
            size += n
            if (size > max) throw IOException("larger than stated")
            sink(buf, n)
        }
    }

    private companion object {
        const val MAX_MANIFEST_BYTES = 1_000_000L
    }
}
