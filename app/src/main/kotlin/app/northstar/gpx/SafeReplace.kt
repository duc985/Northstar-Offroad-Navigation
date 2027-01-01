package app.northstar.gpx

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Writes over a small file in a folder of another app. Android has no way to swap such a file in one step, so the old
 * content is kept until the new one is in the file, and goes back in if writing breaks off.
 */
internal object SafeReplace {
    fun write(new: ByteArray, read: () -> InputStream, write: () -> OutputStream) {
        val old = runCatching { read().use { it.readBytes() } }.getOrNull()
        try {
            write().use { it.write(new) }
            val now = read().use { it.readBytes() }
            // Cloud apps may still show the old content for a moment: only something else is a broken file
            if (!now.contentEquals(new) && !(old != null && now.contentEquals(old))) throw IOException("the file was not written completely")
        } catch (e: Exception) {
            if (old != null && old.isNotEmpty()) runCatching { write().use { it.write(old) } }
            throw e
        }
    }
}
