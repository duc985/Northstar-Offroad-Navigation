package app.northstar.core.gpx

/**
 * Subfolders of the synced `tracks/` and `poi/` folders (e.g. one per day of a trip): the GPX page shows them as
 * groups. The track list itself stays flat – the folder of a file comes from its path in the synced folder.
 */
object GpxFolders {

    /** How deep subfolders are read: one level (`tracks/Day 1/`); folders inside those are left out – no nesting chaos. */
    const val MAX_DEPTH = 1

    /**
     * Folder of a synced file below `tracks/` or `poi/`: "tracks/Day 1/a.gpx" → "Day 1"; "" for a file right in
     * `tracks/` or `poi/`.
     */
    fun folderOf(path: String): String = path.split('/').drop(1).dropLast(1).joinToString("/")

    /** Local file name → folder, for the synced files that lie in a subfolder. */
    fun byLocalName(synced: Collection<FolderSyncPlan.Synced>): Map<String, String> =
        synced.mapNotNull { s -> folderOf(s.path).takeIf { it.isNotEmpty() }?.let { s.localName to it } }.toMap()

    /** Whether a folder or file name can be part of a synced path (no separators, no tab of the stored line format). */
    fun usableName(name: String): Boolean = name.isNotBlank() && '/' !in name && '\t' !in name && name != "." && name != ".."

    /**
     * [items] grouped by [folder] (in their given order within a group): files without a folder first, then the
     * folders by name ("Day 2" before "Day 10").
     */
    fun <T> group(items: List<T>, folder: (T) -> String): List<Pair<String, List<T>>> {
        val groups = items.groupBy(folder)
        val names = groups.keys.filter { it.isNotEmpty() }.sortedWith(NaturalOrder)
        return (listOf("") + names).mapNotNull { name -> groups[name]?.let { name to it } }
    }
}
