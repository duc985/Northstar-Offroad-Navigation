package app.northstar.core.crash

import java.io.File
import java.io.FileOutputStream

/**
 * The last [KEEP] crash reports as text files in [dir], a private folder of the app. They stay there until the rider
 * deletes them; nothing is ever sent.
 */
class CrashStore(private val dir: File) {

    /** Called while the app is dying: everything at once and on the disk before it returns. */
    fun save(text: String, timeMs: Long) {
        dir.mkdirs()
        val old = files()
        // Never older than the ones before, also when the device's clock was set back: else the new one went first
        val id = maxOf(timeMs, (old.lastOrNull()?.let(::id) ?: 0L) + 1)
        val tmp = File(dir, "new.tmp")
        FileOutputStream(tmp).use { it.write(text.toByteArray()); it.fd.sync() }
        if (tmp.renameTo(File(dir, "$PREFIX$id$SUFFIX"))) old.dropLast(KEEP - 1).forEach { it.delete() }
    }

    /** All reports in one text, the newest first; null = there are none. */
    fun text(): String? = files().reversed().mapNotNull { f -> runCatching { f.readText().trim() }.getOrNull()?.ifEmpty { null } }
        .ifEmpty { null }?.joinToString(SEPARATOR)

    /** There is a report the rider hasn't been told about. */
    fun unseen(): Boolean = files().lastOrNull()?.let { it.name != runCatching { seen.readText() }.getOrNull() } ?: false

    fun markSeen() { files().lastOrNull()?.let { seen.writeText(it.name) } }

    fun clear() { files().forEach { it.delete() }; seen.delete() }

    private val seen = File(dir, "seen")
    private fun id(f: File) = f.name.removePrefix(PREFIX).removeSuffix(SUFFIX).toLongOrNull()
    /** Oldest first. */
    private fun files(): List<File> = dir.listFiles().orEmpty()
        .filter { it.name.startsWith(PREFIX) && it.name.endsWith(SUFFIX) && id(it) != null }.sortedBy { id(it) }

    private companion object {
        const val KEEP = 3
        const val PREFIX = "crash-"
        const val SUFFIX = ".txt"
        const val SEPARATOR = "\n\n----------------------------------------\n\n"
    }
}
