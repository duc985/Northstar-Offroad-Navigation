package app.northstar.publiclands

import android.content.Context
import app.northstar.core.publiclands.PublicLandLayer
import app.northstar.core.publiclands.TileKey
import java.io.File

/**
 * The offline tiles on the device: `<app files>/publiclands/<layer key>/<z>/<x>/<y>.img` (PNG or JPEG as the
 * service sent it). Nothing here goes to the network.
 */
class TileStore(context: Context) {
    val root: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "publiclands")

    fun file(layer: PublicLandLayer, t: TileKey) = File(root, "${layer.key}/${t.z}/${t.x}/${t.y}.img")

    fun has(layer: PublicLandLayer, t: TileKey) = file(layer, t).isFile

    /** Saves a downloaded tile (written to a temporary file first, so a cut download never leaves half a tile). */
    fun put(layer: PublicLandLayer, t: TileKey, bytes: ByteArray) {
        val f = file(layer, t)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".part")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) { tmp.delete(); throw java.io.IOException("could not save tile") }
    }

    /** Tiles and bytes of [layer] on the device. Blocking – call it off the main thread. */
    fun usage(layer: PublicLandLayer): Pair<Int, Long> {
        var n = 0; var bytes = 0L
        File(root, layer.key).walkTopDown().filter { it.isFile && it.name.endsWith(".img") }.forEach { n++; bytes += it.length() }
        return n to bytes
    }

    /** Deletes all offline tiles of [layer]. Blocking. */
    fun delete(layer: PublicLandLayer) {
        File(root, layer.key).deleteRecursively()
    }
}
