package app.northstar.gpx

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Writes over a file in a folder of another app. Android has no way to swap such a file in one step, so the old content
 * is kept in [backup] until the new one is in the file, and goes back in if writing breaks off. If there is no room for
 * the backup, the file is not touched at all.
 */
internal class SafeReplace(private val backup: File) {

    fun write(new: () -> InputStream, read: () -> InputStream, write: () -> OutputStream) {
        try {
            val old = keep(read)
            try {
                val wanted = new().use { input -> write().use { copy(input, it) } }
                val now = read().use { copy(it, null) }
                // Cloud apps may still show the old content for a moment: only something else is a broken file
                if (now != wanted && now != old) throw IOException("the file was not written completely")
            } catch (e: Exception) {
                if (old != null && backup.length() > 0) runCatching { backup.inputStream().use { input -> write().use { copy(input, it) } } }
                throw e
            }
        } finally {
            backup.delete()
        }
    }

    /** The app was ended while writing: the backup of then is of no use any more. */
    fun forgetBackup() { backup.delete() }

    /** Copies the old content to [backup] and returns its checksum, null = it can't be read. Throws if it can't be stored. */
    private fun keep(read: () -> InputStream): String? = backup.outputStream().use { out ->
        var full: IOException? = null
        val store = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) = try { out.write(b, off, len) } catch (e: IOException) { full = e; throw e }
        }
        runCatching { read().use { copy(it, store) } }.getOrElse { full?.let { e -> throw e }; null }
    }

    companion object {
        /** Copies [input] to [out] and returns the checksum of what was copied (the source can be a log that grows meanwhile). */
        fun copy(input: InputStream, out: OutputStream?): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val source = DigestInputStream(input, digest)
            val buf = ByteArray(64 * 1024)
            while (true) { val n = source.read(buf); if (n < 0) break; out?.write(buf, 0, n) }
            return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
        }
    }
}
