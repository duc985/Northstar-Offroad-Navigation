package app.northstar.module

/** A stored file of a [MapCompanion]. */
data class CompanionFile(val bytes: Long, val downloadedMs: Long)

/**
 * Files a module needs for the area of every map (offline routing: the routing files). Northstar loads them together
 * with the map, in the same download list, shows them on the Maps page and offers the ones no map uses for deletion.
 * A file may belong to several maps. All functions block: never call them on the main thread.
 */
interface MapCompanion {
    /** What the files are, for the download list: "Routing files". Any thread. */
    val title: String

    /** Names of the files for a map ([mapName] as in the catalog, [bounds] = minLat, minLon, maxLat, maxLon). */
    fun filesFor(mapName: String, bounds: DoubleArray): List<String>

    /** The files on the device by name. */
    fun stored(): Map<String, CompanionFile>

    /** Approximate download size of a file. */
    fun estimateBytes(name: String): Long

    /**
     * Downloads [name], also over an older one, and continues where an earlier try stopped. [check] is called with
     * every block and throws to stop.
     */
    fun download(name: String, check: () -> Unit, progress: (done: Long, total: Long) -> Unit)

    /** Forgets a partly loaded file. */
    fun discardPartial(name: String)

    fun delete(name: String)
}
