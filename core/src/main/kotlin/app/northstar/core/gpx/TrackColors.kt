package app.northstar.core.gpx

/**
 * Colors of the tracks on the map, as they are remembered: the color the rider chose for a track (by track key,
 * "file.gpx#index") and the automatic color slot of each file. Both are kept as sets of strings, "value name".
 */
object TrackColors {
    /** Slots a file can get; the map turns the slot into the color of its first track. */
    const val SLOTS = 3

    fun encodeChosen(colors: Map<String, Int>): Set<String> = colors.map { (key, c) -> "%08x %s".format(java.util.Locale.ROOT, c, key) }.toSet()

    fun decodeChosen(stored: Set<String>): Map<String, Int> = decode(stored) { it.toLongOrNull(16)?.toInt() }

    fun encodeSlots(slots: Map<String, Int>): Set<String> = slots.map { (file, s) -> "$s $file" }.toSet()

    fun decodeSlots(stored: Set<String>): Map<String, Int> = decode(stored) { v -> v.toIntOrNull()?.takeIf { it in 0 until SLOTS } }

    private fun decode(stored: Set<String>, value: (String) -> Int?): Map<String, Int> = buildMap {
        for (s in stored) {
            val name = s.substringAfter(' ', "")
            if (name.isNotEmpty()) value(s.substringBefore(' '))?.let { put(name, it) }
        }
    }

    /**
     * Slots for [files]: a file keeps the one it has, so files coming and going never recolor the others. A new file
     * gets the slot used least. Files that are gone are dropped.
     */
    fun assignSlots(slots: Map<String, Int>, files: List<String>): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        for (f in files) slots[f]?.let { result[f] = it }
        val used = IntArray(SLOTS)
        for (s in result.values) used[s]++
        for (f in files) if (f !in result) {
            val s = used.indices.minBy { used[it] }
            result[f] = s; used[s]++
        }
        return result
    }
}
