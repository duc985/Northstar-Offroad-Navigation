package app.northstar.gpx

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import app.northstar.core.gpx.GpxFile
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.GpxRename
import app.northstar.core.gpx.TrackColors
import java.io.File
import androidx.core.content.edit

/**
 * Imported GPX files are stored as copies in internal app storage (files/gpx).
 * Visibility of individual tracks is kept in SharedPreferences.
 */
class GpxRepository(private val context: Context) {

    /** [colorSlot]: the file's automatic track color ([TrackColors]), set by [loadAll]. */
    data class Entry(val file: File, val gpx: GpxFile, val colorSlot: Int = 0) {
        /** The file's own name; without one the name of its only track; else the file name. */
        val title: String get() = gpx.name ?: gpx.tracks.singleOrNull()?.takeIf { it.hasOwnName }?.name ?: file.nameWithoutExtension
        fun trackKey(index: Int) = "${file.name}#$index"
        /** Visibility key of the file's waypoints (POIs) – shown or hidden apart from its tracks. */
        val poiKey: String get() = "${file.name}#poi"
    }

    private val dir = File(context.filesDir, "gpx").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("tracks", Context.MODE_PRIVATE)

    fun loadAll(): List<Entry> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".gpx", ignoreCase = true) }
            .orEmpty()
            .sortedBy { it.name.lowercase() }
            .mapNotNull { f ->
                runCatching { Entry(f, f.inputStream().buffered().use { GpxParser.parse(it, f.nameWithoutExtension) }) }
                    .onFailure { Log.w(TAG, "skipping unreadable ${f.name}", it) }
                    .getOrNull()
            }
            .let(::withColorSlots)

    /** Gives every file its automatic color, which it keeps from then on. */
    private fun withColorSlots(entries: List<Entry>): List<Entry> {
        val known = colorSlots()
        val slots = TrackColors.assignSlots(known, entries.map { it.file.name })
        if (slots != known) saveColorSlots(slots)
        return entries.map { it.copy(colorSlot = slots.getValue(it.file.name)) }
    }

    private val importer get() = GpxImporter(dir, context.cacheDir)

    /**
     * Imports a GPX file – or a ZIP archive containing GPX files (TET/ACT downloads often come zipped).
     * Each GPX is validated and copied into app storage. Throws if nothing valid was found.
     */
    fun import(uri: Uri): List<Entry> {
        val displayName = queryDisplayName(uri) ?: "import.gpx"
        val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "cannot open $uri" }
        return input.use { importer.import(it, displayName) }.map { (f, gpx) -> Entry(f, gpx) }
    }

    /** Takes one of Northstar's own GPX files (a ride recording) into the track list. */
    fun importFile(file: File): Entry = importer.importFile(file, file.name).let { (f, gpx) -> Entry(f, gpx) }

    fun delete(entry: Entry) = deleteFile(entry.file.name)

    /** Removes the file [name] from the track list (with its visibility, colors and followed state). */
    fun deleteFile(name: String) {
        val hidden = hiddenKeys().filterNot { it.startsWith("$name#") }.toSet()
        prefs.edit { putStringSet(KEY_HIDDEN, hidden) }
        setChosenColors(chosenColors().filterKeys { !it.startsWith("$name#") })
        saveColorSlots(colorSlots() - name)
        if (activeKey?.startsWith("$name#") == true) activeKey = null
        File(dir, name).delete()
    }

    /**
     * Gives [entry] the name [title]: written into the GPX ([GpxRename]) and the file renamed to match (unique in the
     * folder). Visibility, colors and the followed track move with it. Returns the new file.
     */
    fun rename(entry: Entry, title: String): File {
        val text = entry.file.readText(Charsets.UTF_8)
        val renamed = GpxRename.rename(text, title)
        renamed.byteInputStream(Charsets.UTF_8).use { GpxParser.parse(it, title) } // still valid
        val base = GpxImporter.baseName("$title.gpx")
        var target = File(dir, "$base.gpx"); var n = 2
        while (target.exists() && target != entry.file) target = File(dir, "$base (${n++}).gpx")
        val tmp = File(dir, ".rename.tmp")
        tmp.writeText(renamed, Charsets.UTF_8)
        check(tmp.renameTo(target)) { tmp.delete(); "cannot write ${target.name}" }
        if (target != entry.file) entry.file.delete()
        if (target.name != entry.file.name) moveKeys(entry.file.name, target.name)
        return target
    }

    /** Keys "old.gpx#…" (hidden, colored, followed, the track a route hands over to) become "new.gpx#…". */
    private fun moveKeys(old: String, new: String) {
        fun move(k: String) = if (k.startsWith("$old#")) new + k.substring(old.length) else k
        prefs.edit { putStringSet(KEY_HIDDEN, hiddenKeys().map(::move).toSet()) }
        setChosenColors(chosenColors().mapKeys { (k, _) -> move(k) })
        saveColorSlots(colorSlots().mapKeys { (f, _) -> if (f == old) new else f })
        activeKey?.let { activeKey = move(it) }
        val routing = context.getSharedPreferences("routing", Context.MODE_PRIVATE)
        routing.getString("then_key", null)?.let { routing.edit { putString("then_key", move(it)) } }
    }

    /** The folder holding the track list's GPX files (for the synced folder, [SyncFolder]). */
    internal val folder: File get() = dir

    /** Track being followed ("file.gpx#index") and travel direction. */
    var activeKey: String?
        get() = prefs.getString(KEY_ACTIVE, null)
        set(value) { prefs.edit { putString(KEY_ACTIVE, value) } }

    var activeReversed: Boolean
        get() = prefs.getBoolean(KEY_REVERSED, false)
        set(value) { prefs.edit { putBoolean(KEY_REVERSED, value) } }

    /** Track list order: newest file first instead of by name. */
    var sortByDate: Boolean
        get() = prefs.getBoolean(KEY_SORT_DATE, false)
        set(value) { prefs.edit { putBoolean(KEY_SORT_DATE, value) } }

    fun hiddenKeys(): Set<String> = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet()

    fun setHidden(keys: Set<String>) {
        prefs.edit { putStringSet(KEY_HIDDEN, keys) }
    }

    /** Colors the rider chose for single tracks, by track key. */
    fun chosenColors(): Map<String, Int> = TrackColors.decodeChosen(prefs.getStringSet(KEY_COLORS, emptySet()).orEmpty())

    fun setChosenColors(colors: Map<String, Int>) {
        prefs.edit { putStringSet(KEY_COLORS, TrackColors.encodeChosen(colors)) }
    }

    private fun colorSlots(): Map<String, Int> = TrackColors.decodeSlots(prefs.getStringSet(KEY_COLOR_SLOTS, emptySet()).orEmpty())

    private fun saveColorSlots(slots: Map<String, Int>) {
        prefs.edit { putStringSet(KEY_COLOR_SLOTS, TrackColors.encodeSlots(slots)) }
    }

    private fun queryDisplayName(uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private companion object {
        const val TAG = "GpxRepository"
        const val KEY_HIDDEN = "hidden"
        const val KEY_COLORS = "colors"
        const val KEY_COLOR_SLOTS = "color_slots"
        const val KEY_ACTIVE = "active"
        const val KEY_REVERSED = "reversed"
        const val KEY_SORT_DATE = "sort_by_date"
    }
}
