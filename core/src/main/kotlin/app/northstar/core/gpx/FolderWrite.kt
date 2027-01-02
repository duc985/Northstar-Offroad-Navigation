package app.northstar.core.gpx

/**
 * A GPX file of the sync folder that Northstar is writing over. Such a file can't be swapped in one step, so this is
 * remembered before the first byte and forgotten after the last: if the app is ended in between, the next sync finds it
 * and finishes the work from the copy in the track list, which is always whole.
 *
 * [path]: where it was found ("tracks/Day 1/Pass.gpx"), [name]: the name it gets there, [localName]: the copy in the
 * track list, [before]: checksum of the content it had ([NEW] = there was none, [UNKNOWN] = it couldn't be read).
 */
data class FolderWrite(val path: String, val name: String, val localName: String, val before: String) {

    enum class Next {
        /** The new content is in the folder. */
        DONE,
        /** Nothing or only a part of it is there. */
        WRITE,
        /** Something else has been put there since, or it was deleted there: the folder is the source, as in every sync. */
        LEAVE,
    }

    /** [found]: checksum of the content there now, null = no such file. [wanted]: that of the new content. [whole]: it is a valid GPX file. */
    fun next(found: String?, wanted: String, whole: () -> Boolean): Next = when {
        found == wanted -> Next.DONE
        found == null -> if (before == NEW) Next.WRITE else Next.LEAVE
        found == before || !whole() -> Next.WRITE
        else -> Next.LEAVE
    }

    /** Line format for remembering it (tab-separated, like [FolderSyncPlan.encode]). */
    fun encode(): String = "$path\t$name\t$localName\t$before"

    companion object {
        const val NEW = "new"
        const val UNKNOWN = "unknown"

        fun decode(line: String): FolderWrite? = line.split('\t').takeIf { it.size == 4 && it.none(String::isEmpty) }
            ?.let { FolderWrite(it[0], it[1], it[2], it[3]) }
    }
}
