package app.northstar.core.nav

/** Surface runs as text, to keep them between two starts: first line the version, then "<end in m> <class>" per run. */
object SurfaceRunsFormat {
    private const val HEADER = "northstar-surface 1"

    fun write(runs: List<SurfaceRun>): String = buildString {
        append(HEADER).append('\n')
        for (r in runs) append(r.endM).append(' ').append(r.surface.name).append('\n')
    }

    /** Null if [text] is damaged, cut off or from another version: then the map is read again. */
    fun read(text: String): List<SurfaceRun>? {
        val lines = text.split('\n')
        // The last line is complete only with its line break
        if (lines.size < 3 || lines.first() != HEADER || lines.last().isNotEmpty()) return null
        var start = 0.0
        return lines.subList(1, lines.size - 1).map { line ->
            val end = line.substringBefore(' ').toDoubleOrNull()?.takeIf { it.isFinite() && it >= start } ?: return null
            val surface = SurfaceClass.entries.firstOrNull { it.name == line.substringAfter(' ') } ?: return null
            SurfaceRun(start, end, surface).also { start = end }
        }
    }
}
