package app.northstar.core.gpx

/**
 * What to do so the track list mirrors a synced folder (e.g. a Google Drive folder kept on the device by a sync app).
 * The folder is the source: new files are added, changed ones replaced, removed ones dropped from the list.
 * A synced file the rider deleted in Northstar stays deleted until it changes in the folder.
 */
object FolderSyncPlan {

    /** A file in the synced folder; [path] is relative to it (e.g. "tracks/Alps.gpx"). */
    data class RemoteFile(val path: String, val size: Long, val modifiedMs: Long) {
        val stamp: String get() = "$size:$modifiedMs"
    }

    /** A file taken over at an earlier sync: its [stamp] then and the name of its copy in the track list. */
    data class Synced(val path: String, val stamp: String, val localName: String)

    sealed interface Action {
        data class Add(val remote: RemoteFile) : Action
        data class Update(val remote: RemoteFile, val localName: String) : Action
        data class Remove(val synced: Synced) : Action
    }

    /**
     * [remote]: the folder's GPX files now (only call this when listing it worked – an unreadable folder
     * must not empty the track list). [localExists]: whether the copy is still in the track list.
     */
    fun plan(remote: List<RemoteFile>, synced: Collection<Synced>, localExists: (String) -> Boolean): List<Action> {
        val before = synced.associateBy { it.path }
        val now = remote.associateBy { it.path }
        val actions = mutableListOf<Action>()
        for (r in remote) {
            val s = before[r.path]
            when {
                s == null -> actions += Action.Add(r)
                s.stamp == r.stamp -> Unit // unchanged – also when deleted in Northstar
                localExists(s.localName) -> actions += Action.Update(r, s.localName)
                else -> actions += Action.Add(r) // changed in the folder after being deleted here: back in the list
            }
        }
        for (s in synced) if (s.path !in now) actions += Action.Remove(s)
        return actions
    }

    /**
     * Recordings to copy into the folder: those not copied yet or changed since ([uploaded]: name → stamp at the
     * last copy). A recording deleted from the folder is not copied again while it is unchanged.
     */
    fun toUpload(local: Map<String, String>, uploaded: Map<String, String>): List<String> =
        local.filter { (name, stamp) -> uploaded[name] != stamp }.keys.sorted()

    /** Line format for remembering [Synced] entries (tab-separated; paths and names hold no tabs). */
    fun encode(s: Synced): String = "${s.path}\t${s.stamp}\t${s.localName}"

    fun decode(line: String): Synced? = line.split('\t').takeIf { it.size == 3 && it.none(String::isEmpty) }
        ?.let { Synced(it[0], it[1], it[2]) }
}
