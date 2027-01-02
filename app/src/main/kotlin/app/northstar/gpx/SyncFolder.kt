package app.northstar.gpx

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import app.northstar.core.gpx.FolderSyncPlan
import app.northstar.core.gpx.FolderSyncPlan.Action
import app.northstar.core.gpx.FolderWrite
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

    /**
     * What one sync did. [failed]: files of the folder that couldn't be read, [unsaved]: files that couldn't be written there (tried
     * again at the next sync). [error]: the folder couldn't be read (then nothing was removed).
     */
    data class Result(val added: Int, val updated: Int, val removed: Int, val uploaded: Int, val failed: Int, val error: String? = null, val logs: Int = 0, val unsaved: Int = 0) {
        val changedTracks: Boolean get() = added + updated + removed > 0
    }

    private val prefs = context.getSharedPreferences("sync_folder", Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver

    private val treeUri: String? get() = prefs.getString(KEY_TREE, null)
    private val tree: SyncTree? get() = treeUri?.let(open)
    private val baseId: String? get() = prefs.getString(KEY_BASE, null)
    /** Under [LOCK] only: one file at a time. */
    private val replace = SafeReplace(File(context.cacheDir, "sync-old.tmp"))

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
            if (!same) for (key in listOf(KEY_SYNCED, KEY_WRITES, KEY_UPLOADED, KEY_UPLOADED_LOGS)) remove(key)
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

        // First what an earlier write left undone: what still can't be finished is left alone below, so that the rider's change isn't undone
        val synced = syncedFiles()
        val open = finishWrites(tree, base, synced)

        // Tracks and POIs: the folder is the source, one level of subfolders included (e.g. one per day)
        val docs = mutableMapOf<String, String>() // relative path → document id
        val remote = runCatching {
            listOf(TRACKS, POI).flatMap { sub -> gpxFiles(tree, folders.getValue(sub), sub, docs) }
        }.getOrElse { Log.w(TAG, "listing sync folder failed", it); return Result(0, 0, 0, 0, 0, "Sync folder can't be read") }

        val dir = repo.folder
        // A file moved to another folder (e.g. sorted into "Day 1") keeps its copy – name, visibility, followed state:
        // the copies of files gone from their old place may be taken over by a new path with the same content
        val now = remote.map { it.path }.toSet()
        val leaving = synced.values.filter { it.path !in now }.map { it.localName }.toMutableSet()
        for (action in FolderSyncPlan.plan(remote.filter { it.path !in open }, synced.values.filter { it.path !in open }, { File(dir, it).exists() })) {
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
        saveSynced(synced)

        // Recordings and debug logs: copied once per version; the folder is not read back
        val (uploaded, upFailed) = upload(tree, folders.getValue(RECORDINGS), recordings, KEY_UPLOADED)
        val (logs, logFailed) = upload(tree, folders.getValue(DEBUG_LOG), debugLogs, KEY_UPLOADED_LOGS)
        return Result(added, updated, removed, uploaded, failed, logs = logs, unsaved = open.size + upFailed + logFailed)
    }

    /**
     * Renames [entry] in the track list ([GpxRepository.rename]) – and, if it came from the sync folder, there too:
     * the folder's file gets the new content and name, so the next sync (and the sync app) keep the new name.
     * Returns false if the folder's copy couldn't be changed (then the old name comes back with the next change there).
     */
    fun rename(entry: GpxRepository.Entry, title: String): Boolean = synchronized(LOCK) {
        val oldName = entry.file.name
        val file = repo.rename(entry, title)
        val synced = syncedFiles()
        val s = synced.values.firstOrNull { it.localName == oldName } ?: return true // not from the folder
        synced[s.path] = s.copy(localName = file.name) // also if the folder's copy can't be changed: the local one has the new name
        intoFolder(synced, s.path, file.name, file)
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
                // The name first: ended in between, the next sync writes over it (the new name isn't known as copied yet)
                val id = if (oldName != file.name) tree.rename(doc.id, file.name) else doc.id
                replace.write(file::inputStream, { tree.read(id) }, { tree.write(id) })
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
        val synced = syncedFiles()
        val path = synced.values.firstOrNull { it.localName == localName }?.path ?: return true // not from the folder
        intoFolder(synced, path, path.substringAfterLast('/'), local)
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
        val synced = syncedFiles()
        val path = "$POI/${PoiFile.FILE_NAME}"
        val local = File(repo.folder, synced[path]?.localName ?: PoiFile.FILE_NAME)
        // Deleted here but still in the folder: build on the folder's copy, never overwrite it with one POI
        // (it is there, but can't be read: no POI rather than all others lost)
        val before = if (local.exists()) GpxText.decode(local.readBytes()) else {
            val doc = runCatching { tree!!.children(subDir(tree!!, baseId!!, POI)).firstOrNull { it.name == PoiFile.FILE_NAME } }.getOrNull()
            doc?.let { d -> fetch(tree!!, d.id) { GpxText.decode(it.readBytes()) } }
        }
        writeLocal(local, edit(before))
        if (tree == null || baseId == null) return true
        intoFolder(synced, path, PoiFile.FILE_NAME, local, create = true)
    }

    /**
     * Writes [file] of the track list over its copy [path] in the sync folder and gives that the name [name]. Remembered as a
     * [FolderWrite] until it is done. Returns false if it didn't work; the next [sync] tries again. Saves [synced].
     */
    private fun intoFolder(synced: MutableMap<String, FolderSyncPlan.Synced>, path: String, name: String, file: File, create: Boolean = false): Boolean {
        val ok = runCatching {
            val tree = requireNotNull(tree) { "no sync folder" }
            // The folder may be out of reach (card taken out, its app gone): then the next sync that reaches it writes the change
            val dir = runCatching { dirOf(tree, requireNotNull(baseId) { "no sync folder" }, path) }
            val doc = dir.mapCatching { id -> id?.let { child(tree, it, path) } }
            check(doc.isFailure || doc.getOrNull() != null || create) { "$path not in the folder" }
            val before = when {
                doc.isFailure -> openWrites().firstOrNull { it.path == path }?.before ?: if (path in synced) FolderWrite.UNKNOWN else FolderWrite.NEW
                else -> doc.getOrNull()?.let { d -> runCatching { tree.read(d.id).use { SafeReplace.copy(it, null) } }.getOrDefault(FolderWrite.UNKNOWN) } ?: FolderWrite.NEW
            }
            val write = FolderWrite(path, name, file.name, before)
            // On the storage before the folder is touched (commit), together with the local name
            prefs.edit(commit = true) { putSynced(synced); putWrites(openWrites().filter { it.path != path } + write) }
            carryOut(tree, requireNotNull(dir.getOrThrow()) { "$path not in the folder" }, write, file, doc.getOrThrow(), written = false, synced)
        }.onFailure { Log.w(TAG, "writing $path to the sync folder failed", it) }.getOrDefault(false)
        saveSynced(synced)
        return ok
    }

    /** Does [write] and forgets it. Throws if the content couldn't be written; false = it is there, but under its old name. */
    private fun carryOut(
        tree: SyncTree, dirId: String, write: FolderWrite, file: File, doc: SyncTree.Child?, written: Boolean, synced: MutableMap<String, FolderSyncPlan.Synced>,
    ): Boolean {
        var id = doc?.id ?: tree.create(dirId, write.name, dir = false)
        if (!written) replace.write(file::inputStream, { tree.read(id) }, { tree.write(id) })
        val named = write.name == write.path.substringAfterLast('/') ||
            runCatching { id = tree.rename(id, write.name) }.onFailure { Log.w(TAG, "renaming ${write.path} in the sync folder failed", it) }.isSuccess
        val now = tree.children(dirId).first { it.id == id }
        val path = "${write.path.substringBeforeLast('/')}/${now.name}"
        synced.remove(write.path)
        synced[path] = FolderSyncPlan.Synced(path, FolderSyncPlan.RemoteFile(path, now.size, now.modifiedMs).stamp, write.localName)
        prefs.edit { putSynced(synced); forget(write) }
        return named
    }

    /** At the start of the app: finishes what it was ended in, so that no half file stays in the folder until the next [sync]. Background thread. */
    fun finishWrites(): Unit = synchronized(LOCK) {
        if (openWrites().isEmpty()) return
        val tree = tree?.takeIf { it.readable } ?: return
        finishWrites(tree, baseId ?: return, syncedFiles())
    }

    /** Finishes the writes that broke off ([FolderWrite]). Returns the paths of those that still don't work. */
    private fun finishWrites(tree: SyncTree, base: String, synced: MutableMap<String, FolderSyncPlan.Synced>): Set<String> =
        openWrites().also { if (it.isNotEmpty()) replace.forgetBackup() }.filterNot { write ->
            runCatching {
                val file = File(repo.folder, write.localName)
                val dirId = dirOf(tree, base, write.path)
                val doc = dirId?.let { child(tree, it, write.path) }
                val found = doc?.let { d -> tree.read(d.id).use { SafeReplace.copy(it, null) } }
                // Out of reach then, but the same file as at the last sync: nothing newer is written over
                val unchanged = doc != null && found != null && synced[write.path]?.stamp == FolderSyncPlan.RemoteFile(write.path, doc.size, doc.modifiedMs).stamp
                val known = if (write.before == FolderWrite.UNKNOWN && unchanged) write.copy(before = found) else write
                val next = if (!file.exists() || dirId == null) FolderWrite.Next.LEAVE else
                    known.next(found, GpxImporter.sha256(file)) { runCatching { fetch(tree, doc!!.id) { } }.isSuccess }
                Log.i(TAG, "a write that broke off: $next")
                if (next == FolderWrite.Next.LEAVE) prefs.edit { forget(write) }
                else carryOut(tree, dirId!!, write, file, doc, written = next == FolderWrite.Next.DONE, synced)
            }.onFailure { Log.w(TAG, "writing ${write.path} to the sync folder failed again", it) }.isSuccess
        }.map { it.path }.toSet()

    private fun openWrites(): List<FolderWrite> = prefs.getStringSet(KEY_WRITES, emptySet()).orEmpty().mapNotNull(FolderWrite::decode)
    private fun SharedPreferences.Editor.putWrites(writes: List<FolderWrite>) = putStringSet(KEY_WRITES, writes.map { it.encode() }.toSet())
    private fun SharedPreferences.Editor.forget(write: FolderWrite) = putWrites(openWrites().filter { it.path != write.path })

    private fun syncedFiles() = prefs.getStringSet(KEY_SYNCED, emptySet()).orEmpty().mapNotNull(FolderSyncPlan::decode).associateBy { it.path }.toMutableMap()
    private fun SharedPreferences.Editor.putSynced(synced: Map<String, FolderSyncPlan.Synced>) = putStringSet(KEY_SYNCED, synced.values.map(FolderSyncPlan::encode).toSet())
    private fun saveSynced(synced: Map<String, FolderSyncPlan.Synced>) = prefs.edit { putSynced(synced) }

    private fun child(tree: SyncTree, dirId: String, path: String) = tree.children(dirId).firstOrNull { !it.isDir && it.name == path.substringAfterLast('/') }

    /** The rider's permission for the chosen folder is still there. */
    val usable: Boolean get() = tree?.readable == true && baseId != null

    /** Whether the folder is there right now: it can be deleted, or its app gone, while the permission stays. Background thread. */
    val reachable: Boolean get() = usable && runCatching { tree!!.children(baseId!!) }.isSuccess

    /** Writes [bytes] to the file [name] beside tracks/ and poi/, over the one that is there ([SafeReplace]). Returns its time. Throws on failure. */
    fun put(name: String, bytes: ByteArray): Long = synchronized(LOCK) {
        val tree = requireNotNull(tree) { "no sync folder" }
        val base = requireNotNull(baseId) { "no sync folder" }
        val id = tree.children(base).firstOrNull { !it.isDir && it.name == name }?.id ?: tree.create(base, name, dir = false)
        replace.write(bytes::inputStream, { tree.read(id) }, { tree.write(id) })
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
                val id = existing[name] ?: tree.create(dirId, name, dir = false)
                replace.write(file::inputStream, { tree.read(id) }, { tree.write(id) })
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

    /** Document id of the folder holding the synced file [path] ("tracks/Day 1/Pass.gpx" → the folder "Day 1"), null = it is gone. */
    private fun dirOf(tree: SyncTree, base: String, path: String): String? {
        val parts = path.split('/').dropLast(1)
        return parts.drop(1).fold(subDir(tree, base, parts.first()) as String?) { id, name ->
            id?.let { tree.children(it).firstOrNull { c -> c.isDir && c.name == name }?.id }
        }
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
        private const val KEY_WRITES = "writes"
        private const val KEY_UPLOADED = "uploaded"
        private const val KEY_UPLOADED_LOGS = "uploaded_logs"
    }
}
