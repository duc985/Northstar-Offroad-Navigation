package app.northstar.core.settings

import app.northstar.core.json.Json
import app.northstar.core.json.str
import java.security.MessageDigest

/** When the settings file in the sync folder is written and read by itself. */
object AutoSettings {
    /** What was last in step: the [settings] of the app, the [file] as it was then and its time. */
    data class InStep(val settings: String, val file: String?, val fileAtMs: Long)

    enum class Step {
        NOTHING, SAVE, LOAD,
        /** This installation has never saved, but the folder holds a file this device wrote before: the rider decides, nothing is written over it before. */
        ASK,
    }

    /**
     * At the start of the app. [now]: fingerprint of the app's settings; [file] and [fileAtMs]: this device's file in the
     * folder, null = there is none. Changes made here and not saved yet (closed too early, folder not there) come first:
     * only a file somebody else has put there since, and a newer one, is read. [damaged]: the file Northstar writes to is
     * there, but not whole ([isWhole]), and [file] is at best an old copy of it.
     */
    fun atStart(last: InStep?, now: String, file: String?, fileAtMs: Long, damaged: Boolean = false): Step = when {
        last == null && file != null -> Step.ASK
        last == null || now != last.settings || file == null -> Step.SAVE
        file != last.file && fileAtMs > last.fileAtMs -> Step.LOAD
        damaged -> Step.SAVE
        else -> Step.NOTHING
    }

    /**
     * A settings file from its beginning to its end. Writing can break off, and a tablet without power can leave a file with a hole
     * (zeros) in it. What the values are worth is checked when they are read.
     */
    fun isWhole(file: ByteArray): Boolean = String(file).let { '\u0000' !in it && runCatching { Json.parse(it).str("format") == "northstar-settings" }.getOrDefault(false) }

    /**
     * Just installed, so there is nothing of its own yet that settings from before a reinstall could replace unasked.
     * After a day, or an update, the rider has set up something.
     */
    fun justInstalled(installedMs: Long, updatedMs: Long, nowMs: Long): Boolean = updatedMs <= installedMs && nowMs - installedMs in 0..24 * 3_600_000L

    /** The same for the same [values] (preferences file → its values), in whatever order they come. */
    fun fingerprint(values: Map<String, Map<String, Any>>): String = digest(
        values.toSortedMap().filterValues { it.isNotEmpty() }.map { (name, v) ->
            name + v.toSortedMap().map { (k, x) -> "$k=${x.javaClass.simpleName.takeIf { x !is Set<*> }}:${if (x is Set<*>) x.map { it.toString() }.sorted() else x}" }
        }.joinToString("\n").toByteArray(),
    )

    fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
