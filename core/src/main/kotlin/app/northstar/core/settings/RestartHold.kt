package app.northstar.core.settings

/** Loaded settings are read with a restart of Northstar. Not while that would cut something off: then at the next start. */
object RestartHold {
    const val DOWNLOAD = "a download"
    const val RECORDING = "a recording"

    /** What a restart would cut off, as the start of a sentence: "A download and a recording are running"; null = nothing, restart. */
    fun reason(running: List<String>): String? {
        val all = running.distinct().sorted()
        if (all.isEmpty()) return null
        val names = if (all.size == 1) all.single() else all.dropLast(1).joinToString(", ") + " and " + all.last()
        return names.replaceFirstChar { it.uppercase() } + if (all.size == 1) " is running" else " are running"
    }
}
