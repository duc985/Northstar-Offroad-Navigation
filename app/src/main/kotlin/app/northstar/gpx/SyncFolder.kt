package app.northstar.gpx

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import app.northstar.core.gpx.FolderSyncPlan
import app.northstar.core.gpx.FolderSyncPlan.Action
import app.northstar.core.gpx.GpxFolders
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.GpxText
import app.northstar.core.gpx.PoiFile
import app.northstar.core.gpx.Waypoint
import java.io.File
import androidx.core.content.edit
import androidx.core.net.toUri

/**
 * A folder on the device that a sync app (e.g. FolderSync with Google Drive) keeps in step with the cloud:
 * `northstar/tracks` and `northstar/poi` (with one level of subfolders, shown as groups: [folders]) are mirrored into the track list, finished ride recordings are copied to
 * `northstar/recordings` and the debug log (if switched on) to `northstar/debuglog`. The rider picks the folder once (system picker, lasting access); Northstar itself never
 * goes online for this. Files from the folder are untrusted like any import: size-limited and parsed before use.
 */
class SyncFolder internal constructor(private val context: Context, private val repo: GpxRepository, private val open: (String) -> SyncTree) {
    constructor(context: Context, repo: GpxRepository) : this(context, repo, { DocumentTree(context.contentResolver, it.toUri()) })

    /** What one sync did. [error]: the folder couldn't be read (then nothing was removed). */
    data class Result(val added: Int, val updated: Int, val removed: Int, val uploaded: Int, val failed: Int, val error: String? = null, val logs: Int = 0) {
        val changedTracks: Boolean get() = added + updated + removed > 0
    }

    private val prefs = context.getSharedPreferences("sync_folder", Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver

    private val treeUri: String? get() = prefs.getString(KEY_TREE, null)
    private val tree: SyncTree? get() = treeUri?.let(open)
    private val baseId: String? get() = prefs.getString(KEY_BASE, null)

    /** Shown name of the chosen folder ("…/northstar"), null = none chosen. */
    val label: String? get() = prefs.getString(KEY_LABEL, null)?.takeIf { treeUri != null }

    /**
     * Takes [uri] (from the folder picker) as the sync folder: the picked folder itself if it is called "northstar",
     * else its "northstar" subfolder (created if missing). Creates tracks, poi, recordings and debuglog in it. Throws on failure.
     */
    fun choose(uri: Uri) {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val rootId = DocumentsContract.getTreeDocumentId(uri)
        val rootName = displayName(uri, rootId) ?: "folder"
        val picked = open(uri.toString())
        val base = if (rootName.equals(BASE, ignoreCase = true)) rootId else subDir(picked, rootId, BASE)
        for (sub in SUBFOLDERS) subDir(picked, base, sub)
        val old = treeUri?.toUri()
        if (old != null && old != uri) runCatching { resolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        connect(uri.toString(), base, if (base == rootId) rootName else "$rootName/$BASE")
    }

    /**
     * Remembers the folder [base] in [tree]. In another folder than before nothing is known yet: what came from the old one
     * stays in the list, no longer synced, and all recordings are copied into the new one. The same folder picked again goes on.
     */
    internal fun connect(tree: String, base: String, label: String): Unit = synchronized(LOCK) {
        val same = treeUri?.let(::provider) == provider(tree) && baseId == base
        prefs.edit {
            if (!same) for (key in listOf(KEY_SYNCED, KEY_UPLOADED, KEY_UPLOADED_LOGS)) remove(key)
            putString(KEY_TREE, tree)
            putString(KEY_BASE, base)
            putString(KEY_LABEL, label)
        }
    }

    /** The app behind a folder address: "content://provider/tree/…" (document ids are only unique within one). */
    private fun provider(tree: String) = tree.substringAfter("://").substringBefore('/')

    /**
     * Brings the track list in line with tracks/ and poi/, and copies new recordings ([recordings]) to recordings/ and the debug log files ([debugLogs]) to debuglog/.
     * Null when no folder is chosen. Runs on a background thread; one sync at a time.
     */
    fun sync(recordings: List<File>, debugLogs: List<File> = emptyList()): Result? = synchronized(LOCK) {
        val tree = tree ?: return null
        val base = baseId ?: return null
        if (!tree.readable) {
            return Result(0, 0, 0, 0, 0, "No access to the sync folder any more – please choose it again")
        }
        var added = 0; var updated = 0; var removed = 0; var failed = 0
        val folders = runCatching { SUBFOLDERS.associateWith { subDir(tree, base, it) } }
            .getOrElse { Log.w(TAG, "sync folder unreadable", it); return Result(0, 0, 0, 0, 0, "Sync folder can't be read") }

        // Tracks and POIs: the folder is the source, one level of subfolders included (e.g. one per day)
        val docs = mutableMapOf<String, String>() // relative path → document id
        val remote = runCatching {
            listOf(TRACKS, POI).flatMap { sub -> gpxFiles(tree, folders.getValue(sub), sub, docs) }
        }.getOrElse { Log.w(TAG, "listing sync folder failed", it); return Result(0, 0, 0, 0, 0, "Sync folder can't be read") }

        val synced = prefs.getStringSet(KEY_SYNCED, emptySet()).orEmpty().mapNotNull(FolderSyncPlan::decode).associateBy { it.path }.toMutableMap()
        val dir = repo.folder
        // A file moved to another folder (e.g. sorted into "Day 1") keeps its copy – name, visibility, followed state:
        // the copies of files gone from their old place may be taken over by a new path with the same content
        val now = remote.map { it.path }.toSet()
        val leaving = synced.values.filter { it.path !in now }.map { it.localName }.toMutableSet()
        for (action in FolderSyncPlan.plan(remote, synced.values, { File(dir, it).exists() })) {
            runCatching {
                when (action) {
                    is Action.Add -> {
                        val owned = synced.values.map { it.localName }.toSet() - leaving
                        val name = fetch(tree, docs.getValue(action.remote.path)) { tmp -> adoptOrCopy(tmp, action.remote.path, owned) }
                        synced[action.remote.path] = FolderSyncPlan.Synced(action.remote.path, action.remote.stamp, name)
                        if (name !in leaving) repo.restoreParts(name) // new here, not just moved
                        leaving -= name // taken over once only
                        added++
                    }
                    is Action.Update -> {
                        fetch(tree, docs.getValue(action.remote.path)) { tmp -> putInList(tmp, File(dir, action.localName)) }
                        repo.restoreParts(action.localName)
                        synced[action.remote.path] = FolderSyncPlan.Synced(action.remote.path, action.remote.stamp, action.localName)
                        updated++
                    }
                    is Action.Remove -> {
                        val movedOn = synced.values.any { it.path != action.synced.path && it.localName == action.synced.localName }
                        if (!movedOn && File(dir, action.synced.localName).exists()) { repo.deleteFile(action.synced.localName); removed++ }
                        synced.remove(action.synced.path)
                    }
                }
            }.onFailure { failed++; Log.w(TAG, "sync: $action failed", it) }
        }
        prefs.edit { putStringSet(KEY_SYNCED, synced.values.map(FolderSyncPlan::encode).toSet()) }

        // Recordings and debug logs: copied once per version; the folder is not read back
        val (uploaded, upFailed) = upload(tree, folders.getValue(RECORDINGS), recordings, KEY_UPLOADED)
        val (logs, logFailed) = upload(tree, folders.getValue(DEBUG_LOG), debugLogs, KEY_UPLOADED_LOGS)
        failed += upFailed + logFailed
        return Result(added, updated, removed, uploaded, failed, logs = logs)
    }

    /**
     * Renames [entry] in the track list ([GpxRepository.rename]) – and, if it came from the sync folder, there too:
     * the folder's file gets the new content and name, so the next sync (and the sync app) keep the new name.
     * Returns false if the folder's copy couldn't be changed (then the old name comes back with the next change there).
     */
    fun rename(entry: GpxRepository.Entry, title: String): Boolean = synchronized(LOCK) {
        val oldName = entry.file.name
        val file = repo.rename(entry, title)
        val synced = prefs.getStringSet(KEY_SYNCED, emptySet()).orEmpty().mapNotNull(FolderSyncPlan::decode).associateBy { it.path }.toMutableMap()
        val s = synced.values.firstOrNull { it.localName == oldName } ?: return true // not from the folder
        val tree = tree; val base = baseId
        val ok = runCatching {
            requireNotNull(tree); requireNotNull(base)
            val dirId = dirOf(tree, base, s.path)
            val doc = requireNotNull(tree.children(dirId).firstOrNull { it.name == s.path.substringAfterLast('/') }) { "${s.path} not in the folder" }
            var id = doc.id
            tree.write(id).use { out -> file.inputStream().use { it.copyTo(out) } }
            if (doc.name != file.name) id = tree.rename(id, file.name)
            val now = tree.children(dirId).first { it.id == id }
            synced.remove(s.path)
            val path = "${s.path.substringBeforeLast('/')}/${now.name}"
            synced[path] = FolderSyncPlan.Synced(path, FolderSyncPlan.RemoteFile(path, now.size, now.modifiedMs).stamp, file.name)
        }.onFailure { Log.w(TAG, "renaming ${s.path} in the sync folder failed", it) }.isSuccess
        // Without the folder's copy changed: keep the link (the local copy has the new name)
        if (!ok) synced[s.path] = s.copy(localName = file.name)
        prefs.edit { putStringSet(KEY_SYNCED, synced.values.map(FolderSyncPlan::encode).toSet()) }
        ok
    }

    /**
     * The recording [oldName] is now [file]: its copy in recordings/ gets the new name and content, instead of a second
     * copy beside the old one. One that was never copied, or that the rider deleted there, is left to the next [sync].
     */
    fun renameRecording(oldName: String, file: File): Unit = synchronized(LOCK) {
        val tree = tree ?: return
        val base = baseId ?: return
        val uploaded = uploadedStamps(KEY_UPLOADED)
        if (uploaded.remove(oldName) == null) return
        runCatching {
            val dirId = subDir(tree, base, RECORDINGS)
            tree.children(dirId).firstOrNull { it.name == oldName }?.let { doc ->
                tree.write(doc.id).use { out -> file.inputStream().use { it.copyTo(out) } }
                if (oldName != file.name) tree.rename(doc.id, file.name)
            }
            uploaded[file.name] = uploadStamp(file)
        }.onFailure { Log.w(TAG, "renaming $oldName in the sync folder failed – copied anew", it) }
        saveUploaded(KEY_UPLOADED, uploaded)
    }

    /**
     * Adds a waypoint to the rider's own POI file ([PoiFile]) in the track list and, with a sync folder, writes the
     * file to poi/ there. Returns false if the folder's copy couldn't be written.
     */
    fun addPoi(name: String, lat: Double, lon: Double, desc: String?): Boolean = editPois { PoiFile.append(it, name, lat, lon, desc) }

    /** Removes one waypoint from the file [localName] of the track list (here and in the sync folder, like [addPoi]). */
    fun removePoi(localName: String, w: Waypoint): Boolean = editFile(localName) { PoiFile.remove(it, w) }

    /** Gives one waypoint of the file [localName] the name and symbol of [new] (here and in the sync folder). */
    fun changePoi(localName: String, old: Waypoint, new: Waypoint): Boolean = editFile(localName) { PoiFile.change(it, old, new) }

    /**
     * Rewrites a file of the track list and, if it came from the sync folder, its copy there. Returns false if only
     * the folder's copy couldn't be written. Text that doesn't fit its encoding is refused rather than damaged ([GpxText]).
     */
    private fun editFile(localName: String, edit: (String) -> String): Boolean = synchronized(LOCK) {
        val local = File(repo.folder, localName)
        writeLocal(local, edit(GpxText.decode(local.readBytes())))
        val synced = prefs.getStringSet(KEY_SYNCED, emptySet()).orEmpty().mapNotNull(FolderSyncPlan::decode).associateBy { it.path }.toMutableMap()
        val path = synced.values.firstOrNull { it.localName == localName }?.path ?: return true // not from the folder
        val ok = runCatching {
            val tree = requireNotNull(tree); val dirId = dirOf(tree, requireNotNull(baseId), path)
            val doc = requireNotNull(tree.children(dirId).firstOrNull { it.name == path.substringAfterLast('/') }) { "$path not in the folder" }
            tree.write(doc.id).use { out -> local.inputStream().use { it.copyTo(out) } }
            val now = tree.children(dirId).first { it.id == doc.id }
            synced[path] = FolderSyncPlan.Synced(path, FolderSyncPlan.RemoteFile(path, now.size, now.modifiedMs).stamp, localName)
        }.onFailure { Log.w(TAG, "writing $path to the sync folder failed", it) }.isSuccess
        prefs.edit { putStringSet(KEY_SYNCED, synced.values.map(FolderSyncPlan::encode).toSet()) }
        ok
    }

    /** Replaces [file] with [xml] in one step, after checking that it is still valid. */
    private fun writeLocal(file: File, xml: String) {
        xml.byteInputStream(Charsets.UTF_8).use { GpxParser.parse(it, PoiFile.NAME) }
        val tmp = File(repo.folder, ".poi.tmp")
        tmp.writeText(xml, Charsets.UTF_8)
        check(tmp.renameTo(file)) { tmp.delete(); "cannot write ${file.name}" }
    }

    /**
     * Local file name → its subfolder of tracks/ or poi/ ("Day 1"), for the files that lie in one.
     * The GPX page groups them by it.
     */
    val folders: Map<String, String> get() = GpxFolders.byLocalName(prefs.getStringSet(KEY_SYNCED, emptySet()).orEmpty().mapNotNull(FolderSyncPlan::decode))

    /** File name of the rider's own POI file in the track list. */
    val ownPoiFile: String get() = prefs.getStringSet(KEY_SYNCED, emptySet()).orEmpty().mapNotNull(FolderSyncPlan::decode)
        .firstOrNull { it.path == "$POI/${PoiFile.FILE_NAME}" }?.localName ?: PoiFile.FILE_NAME

    private fun editPois(edit: (before: String?) -> String): Boolean = synchronized(LOCK) {
        val synced = prefs.getStringSet(KEY_SYNCED, emptySet()).orEmpty().mapNotNull(FolderSyncPlan::decode).associateBy { it.path }.toMutableMap()
        val path = "$POI/${PoiFile.FILE_NAME}"
        val local = File(repo.folder, synced[path]?.localName ?: PoiFile.FILE_NAME)
        // Deleted here but still in the folder: build on the folder's copy, never overwrite it with one POI
        // (it is there, but can't be read: no POI rather than all others lost)
        val before = if (local.exists()) GpxText.decode(local.readBytes()) else {
            val doc = runCatching { tree!!.children(subDir(tree!!, baseId!!, POI)).firstOrNull { it.name == PoiFile.FILE_NAME } }.getOrNull()
            doc?.let { d -> fetch(tree!!, d.id) { GpxText.decode(it.readBytes()) } }
        }
        writeLocal(local, edit(before))
        val tree = tree ?: return true
        val base = baseId ?: return true
        val ok = runCatching {
            val dirId = subDir(tree, base, POI)
            val existing = tree.children(dirId).firstOrNull { it.name == PoiFile.FILE_NAME }
            val id = existing?.id ?: tree.create(dirId, PoiFile.FILE_NAME, dir = false)
            tree.write(id).use { out -> local.inputStream().use { it.copyTo(out) } }
            val now = tree.children(dirId).first { it.id == id }
            val p = "$POI/${now.name}"
            synced[p] = FolderSyncPlan.Synced(p, FolderSyncPlan.RemoteFile(p, now.size, now.modifiedMs).stamp, local.name)
        }.onFailure { Log.w(TAG, "writing $path to the sync folder failed", it) }.isSuccess
        prefs.edit { putStringSet(KEY_SYNCED, synced.values.map(FolderSyncPlan::encode).toSet()) }
        ok
    }

    /** The rider's permission for the chosen folder is still there. */
    val usable: Boolean get() = tree?.readable == true && baseId != null

    /** Whether the folder is there right now: it can be deleted, or its app gone, while the permission stays. Background thread. */
    val reachable: Boolean get() = usable && runCatching { tree!!.children(baseId!!) }.isSuccess

    /** Writes [bytes] to the file [name] beside tracks/ and poi/, over the one that is there ([SafeReplace]). Returns its time. Throws on failure. */
    fun put(name: String, bytes: ByteArray): Long = synchronized(LOCK) {
        val tree = requireNotNull(tree) { "no sync folder" }
        val base = requireNotNull(baseId) { "no sync folder" }
        val id = tree.children(base).firstOrNull { !it.isDir && it.name == name }?.id ?: tree.create(base, name, dir = false)
        SafeReplace.write(bytes, { tree.read(id) }, { tree.write(id) })
        tree.children(base).firstOrNull { it.id == id }?.modifiedMs ?: 0
    }

    internal class Beside(val name: String, val modifiedMs: Long, val bytes: ByteArray)

    /** The files beside tracks/ and poi/ whose name is [wanted], newest first, read one by one; larger than [maxBytes] or unreadable: left out. */
    internal fun filesBeside(maxBytes: Int, wanted: (String) -> Boolean): Sequence<Beside> {
        val tree = tree?.takeIf { it.readable } ?: return emptySequence()
        val base = baseId ?: return emptySequence()
        return tree.children(base).filter { !it.isDir && it.size <= maxBytes && wanted(it.name) }.sortedByDescending { it.modifiedMs }.asSequence()
            .mapNotNull { c -> runCatching { Beside(c.name, c.modifiedMs, tree.read(c.id).use { it.readBytes() }) }.getOrNull() }
    }

    /** Copies new or changed [files] into the folder [dirId]; what was copied is remembered under [key]. Returns (copied, failed). */
    private fun upload(tree: SyncTree, dirId: String, files: List<File>, key: String): Pair<Int, Int> {
        var copied = 0; var failed = 0
        val before = uploadedStamps(key)
        val local = files.associate { it.name to uploadStamp(it) }
        val pending = FolderSyncPlan.toUpload(local, before)
        if (pending.isEmpty()) return 0 to 0
        val existing = runCatching { tree.children(dirId).associate { it.name to it.id } }.getOrDefault(emptyMap())
        for (name in pending) {
            val file = files.first { it.name == name }
            runCatching {
                tree.write(existing[name] ?: tree.create(dirId, name, dir = false)).use { out -> file.inputStream().use { it.copyTo(out) } }
                before[name] = local.getValue(name)
                copied++
            }.onFailure { failed++; Log.w(TAG, "copying $name failed", it) }
        }
        saveUploaded(key, before)
        return copied to failed
    }

    /** File name → stamp at its last copy into the folder. */
    private fun uploadedStamps(key: String): MutableMap<String, String> = prefs.getStringSet(key, emptySet()).orEmpty()
        .mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap().toMutableMap()

    private fun saveUploaded(key: String, stamps: Map<String, String>) = prefs.edit { putStringSet(key, stamps.map { (k, v) -> "$k\t$v" }.toSet()) }

    private fun uploadStamp(file: File) = "${file.length()}:${file.lastModified()}"

    /** Copies a document into a temporary file (size-limited), checks it is valid GPX and hands it to [use]. */
    private fun <T> fetch(tree: SyncTree, docId: String, use: (File) -> T): T {
        val tmp = File.createTempFile("sync", ".gpx", context.cacheDir)
        try {
            tree.read(docId).use { input ->
                tmp.outputStream().use { GpxImporter.copyLimited(input, it, GpxImporter.MAX_GPX_BYTES, "GPX") }
            }
            tmp.inputStream().buffered().use { GpxParser.parse(it, "sync") } // throws if not valid GPX
            return use(tmp)
        } finally {
            tmp.delete()
        }
    }

    /**
     * A new file from the folder: if the same content is in the list already (imported by hand before), that copy
     * becomes the synced one – no duplicate. Else copied in under the folder file's name. Returns the local name.
     */
    private fun adoptOrCopy(tmp: File, path: String, owned: Set<String>): String {
        val dir = repo.folder
        val hash = GpxImporter.sha256(tmp)
        dir.listFiles { f -> f.isFile && f.name !in owned && f.length() == tmp.length() }.orEmpty()
            .firstOrNull { GpxImporter.sha256(it) == hash }?.let { return it.name }
        val base = GpxImporter.baseName(path.substringAfterLast('/'))
        var target = File(dir, "$base.gpx"); var n = 2
        while (target.exists()) target = File(dir, "$base (${n++}).gpx")
        putInList(tmp, target)
        return target.name
    }

    /** In one step: with a full storage or the app closed meanwhile the list never holds half a file. */
    private fun putInList(tmp: File, target: File) {
        val part = File(repo.folder, ".sync.tmp")
        try {
            tmp.copyTo(part, overwrite = true)
            check(part.renameTo(target)) { "cannot write ${target.name}" }
        } finally {
            part.delete()
        }
    }

    /**
     * The GPX files in the folder [dirId] and its subfolders ([GpxFolders.MAX_DEPTH] level; deeper ones are ignored),
     * as paths below [prefix] ("tracks/Day 1/Pass.gpx"); their document ids go into [docs]. Names that can't be part of a path are left out.
     */
    private fun gpxFiles(tree: SyncTree, dirId: String, prefix: String, docs: MutableMap<String, String>, depth: Int = 0): List<FolderSyncPlan.RemoteFile> =
        tree.children(dirId).filter { GpxFolders.usableName(it.name) && !it.name.startsWith(".") }.flatMap { c ->
            val path = "$prefix/${c.name}"
            when {
                c.isDir -> if (depth < GpxFolders.MAX_DEPTH) gpxFiles(tree, c.id, path, docs, depth + 1) else emptyList()
                c.name.endsWith(".gpx", ignoreCase = true) -> { docs[path] = c.id; listOf(FolderSyncPlan.RemoteFile(path, c.size, c.modifiedMs)) }
                else -> emptyList()
            }
        }

    /** Document id of the folder holding the synced file [path] ("tracks/Day 1/Pass.gpx" → the folder "Day 1"). */
    private fun dirOf(tree: SyncTree, base: String, path: String): String {
        val parts = path.split('/').dropLast(1)
        var id = subDir(tree, base, parts.first())
        for (name in parts.drop(1)) {
            id = requireNotNull(tree.children(id).firstOrNull { it.isDir && it.name == name }) { "folder $name not in the sync folder" }.id
        }
        return id
    }

    /** Document id of the subfolder [name] of [parentId] (any letter case), created if missing. */
    private fun subDir(tree: SyncTree, parentId: String, name: String): String {
        tree.children(parentId).firstOrNull { it.isDir && it.name.equals(name, ignoreCase = true) }?.let { return it.id }
        return tree.create(parentId, name, dir = true)
    }

    private fun displayName(tree: Uri, docId: String): String? = runCatching {
        resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, docId), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    companion object {
        private const val TAG = "SyncFolder"
        private val LOCK = Any()
        const val BASE = "northstar"
        const val TRACKS = "tracks"
        const val POI = "poi"
        const val RECORDINGS = "recordings"
        const val DEBUG_LOG = "debuglog"
        private val SUBFOLDERS = listOf(TRACKS, POI, RECORDINGS, DEBUG_LOG)
        private const val KEY_TREE = "tree"
        private const val KEY_BASE = "base"
        private const val KEY_LABEL = "label"
        private const val KEY_SYNCED = "synced"
        private const val KEY_UPLOADED = "uploaded"
        private const val KEY_UPLOADED_LOGS = "uploaded_logs"
    }
}
