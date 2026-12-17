package app.northstar.core.gpx

/**
 * Which POIs of a file are hidden on the map, kept in the set of hidden keys: [fileKey] hides all of them at once,
 * a key of its own ([key]) a single one.
 */
object PoiVisibility {
    /**
     * Key of one POI: by its place and description, so a new name or symbol, or other POIs coming and going, don't
     * change it. The description (it holds the time) tells POIs saved at the very same place apart.
     */
    fun key(fileKey: String, w: Waypoint) =
        "$fileKey:${Math.round(w.lat * 1e6)},${Math.round(w.lon * 1e6)}" + w.description?.let { ",${it.hashCode()}" }.orEmpty()

    fun isShown(hidden: Set<String>, fileKey: String, w: Waypoint) = fileKey !in hidden && key(fileKey, w) !in hidden

    /** [hidden] after showing or hiding only [w] of the file's POIs [all]; the others stay as they are. */
    fun set(hidden: Set<String>, fileKey: String, all: List<Waypoint>, w: Waypoint, visible: Boolean): Set<String> {
        val key = key(fileKey, w)
        if (!visible) return hidden + key
        // All were hidden at once: from now on one by one
        val single = if (fileKey in hidden) hidden - fileKey + all.map { key(fileKey, it) } else hidden
        return single - key
    }

    /** [hidden] after showing or hiding all POIs of the file. */
    fun setAll(hidden: Set<String>, fileKey: String, visible: Boolean): Set<String> =
        hidden.filterNot { it.startsWith("$fileKey:") }.toSet().let { if (visible) it - fileKey else it + fileKey }
}
