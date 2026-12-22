package app.northstar.overlays

import android.content.Context
import app.northstar.core.overlay.OverlayManifest
import app.northstar.core.overlay.OverlayPack
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * The packs that came with the app (assets `overlays/`: `manifest.json` and `<key>.mbtiles`, only in the test build).
 * SQLite needs a real file, so a pack is copied to `<app files>/overlays/` once and checked against the manifest.
 */
internal class PackStore(private val context: Context) {
    private val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "overlays")

    fun packs(): List<OverlayPack> =
        OverlayManifest.parse(context.assets.open("$ASSETS/manifest.json").use { it.readBytes() }.decodeToString())

    /** The pack as a file, copied from the assets if it is not there yet. Blocking. */
    fun install(pack: OverlayPack): File {
        // The checksum is part of the name: a newer pack never meets the old file
        val file = File(dir, "${pack.key}-${pack.sha256.take(12)}.mbtiles")
        if (file.length() == pack.bytes) return file
        dir.mkdirs()
        val part = File(dir, file.name + ".part")
        try {
            val md = MessageDigest.getInstance("SHA-256")
            var size = 0L
            context.assets.open("$ASSETS/${pack.key}.mbtiles").use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        size += n
                        if (size > pack.bytes) throw IOException("pack ${pack.key} is larger than stated")
                        md.update(buf, 0, n); out.write(buf, 0, n)
                    }
                }
            }
            val sha = md.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            if (size != pack.bytes || sha != pack.sha256) throw IOException("pack ${pack.key} is damaged")
            dir.listFiles { f -> f.name.startsWith("${pack.key}-") && f.name.endsWith(".mbtiles") }.orEmpty().forEach { it.delete() }
            if (!part.renameTo(file)) throw IOException("cannot store pack ${pack.key}")
        } finally {
            part.delete()
        }
        return file
    }

    companion object {
        const val ASSETS = "overlays"
    }
}
