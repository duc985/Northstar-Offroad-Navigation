package app.northstar.core.gpx

/**
 * Gives a GPX file a new name by editing its text, leaving everything else as it is: the name in `<metadata>`
 * (added if missing – it is what the track list shows), and for a file with a single `<trk>` that track's name too
 * (shown while following it). Works for GPX 1.0 and 1.1 (the parser prefers the metadata name).
 */
object GpxRename {

    private val GPX_OPEN = Regex("<gpx\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val METADATA = Regex("<metadata\\b[^>/]*>([\\s\\S]*?)</metadata>", RegexOption.IGNORE_CASE)
    private val METADATA_EMPTY = Regex("<metadata\\b[^>]*/>", RegexOption.IGNORE_CASE)
    private val NAME = Regex("<name\\b[^>]*>[\\s\\S]*?</name>|<name\\b[^>]*/>", RegexOption.IGNORE_CASE)
    private val NAME_FIRST = Regex("^\\s*<name\\b", RegexOption.IGNORE_CASE)
    private val TRK = Regex("<trk\\b[^>/]*>([\\s\\S]*?)</trk>", RegexOption.IGNORE_CASE)
    private val RTE = Regex("<rte\\b", RegexOption.IGNORE_CASE)

    /** The file [xml] with the name [newName]. Throws if it isn't a GPX file. */
    fun rename(xml: String, newName: String): String {
        val title = newName.trim()
        require(title.isNotEmpty()) { "empty name" }
        val name = "<name>${escape(title)}</name>"
        var out = METADATA.find(xml)?.let { m -> setName(xml, m, name) }
            ?: METADATA_EMPTY.find(xml)?.let { m -> xml.replaceRange(m.range, "<metadata>$name</metadata>") }
            ?: requireNotNull(GPX_OPEN.find(xml)) { "not a GPX file" }.let { open ->
                xml.replaceRange(open.range.last + 1, open.range.last + 1, "<metadata>$name</metadata>")
            }
        // One track and no route: the track carries the name too
        val tracks = TRK.findAll(out).toList()
        if (tracks.size == 1 && !RTE.containsMatchIn(out)) out = setName(out, tracks[0], name)
        return out
    }

    /** Sets the name directly inside the element [m] (group 1 = its content): a leading <name> is replaced, else added. */
    private fun setName(xml: String, m: MatchResult, name: String): String {
        val content = m.groups[1]!!
        val inner = content.value
        // Only a <name> right at the start belongs to the element itself (<author>/<link> hold their own)
        val newInner = if (NAME_FIRST.containsMatchIn(inner)) NAME.replaceFirst(inner, Regex.escapeReplacement(name)) else name + inner
        return xml.replaceRange(content.range, newInner)
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
