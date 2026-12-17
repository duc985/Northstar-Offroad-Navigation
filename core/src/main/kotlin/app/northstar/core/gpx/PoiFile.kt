package app.northstar.core.gpx

import java.util.Locale

/** The rider's own POI file ("My POIs.gpx"): waypoints added from the search are appended to it. */
object PoiFile {
    const val NAME = "My POIs"
    const val FILE_NAME = "$NAME.gpx"

    /** [xml] (null = no file yet) with one more waypoint at the end. Throws if [xml] isn't a GPX file. */
    fun append(xml: String?, name: String, lat: Double, lon: Double, desc: String?): String {
        require(lat in -90.0..90.0 && lon in -180.0..180.0) { "position out of range" }
        val wpt = buildString {
            append(String.format(Locale.ROOT, "<wpt lat=\"%.7f\" lon=\"%.7f\">", lat, lon))
            append("<name>").append(escape(name.trim().ifEmpty { "POI" })).append("</name>")
            desc?.trim()?.takeIf { it.isNotEmpty() }?.let { append("<desc>").append(escape(it)).append("</desc>") }
            append("</wpt>\n")
        }
        if (xml == null) {
            return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<gpx version=\"1.1\" creator=\"Northstar\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n" +
                "<metadata><name>$NAME</name></metadata>\n$wpt</gpx>\n"
        }
        val end = xml.lastIndexOf("</gpx>", ignoreCase = true)
        require(end >= 0) { "not a GPX file" }
        // GPX 1.1 wants waypoints before routes and tracks
        val firstTrack = Regex("<(rte|trk)\\b", RegexOption.IGNORE_CASE).find(xml)?.range?.first
        val at = firstTrack ?: end
        return xml.substring(0, at) + wpt + xml.substring(at)
    }

    /**
     * [xml] without the waypoint [w] (as read from this file); everything else stays as it is. The result is read back
     * and must hold exactly the other waypoints. Throws if [w] isn't in the file or nothing would be left in it.
     */
    fun remove(xml: String, w: Waypoint): String {
        val before = read(xml)
        require(w in before) { "POI not in the file" }
        return blocks(xml, before.indexOf(w), before.size).map { xml.removeRange(it) }
            .firstOrNull { out -> runCatching { read(out) }.getOrNull() == before - w }
            ?: throw IllegalArgumentException("POI can't be removed")
    }

    /**
     * [xml] with name and symbol of the waypoint [old] (as read from this file) changed to those of [new]; everything
     * else (position, texts, extensions, the other waypoints) stays as it is. The result is read back and checked.
     */
    fun change(xml: String, old: Waypoint, new: Waypoint): String {
        val before = read(xml)
        val at = before.indexOf(old)
        require(at >= 0) { "POI not in the file" }
        val target = old.copy(name = new.name?.trim()?.ifEmpty { null }, sym = new.sym?.trim()?.ifEmpty { null })
        if (target == old) return xml
        val expected = before.toMutableList().also { it[at] = target }
        return blocks(xml, at, before.size).map { r ->
            var block = xml.substring(r)
            if (target.name != old.name) block = setChild(block, "name", target.name, BEHIND_NAME)
            if (target.sym != old.sym) block = setChild(block, "sym", target.sym, BEHIND_SYM)
            xml.replaceRange(r, block)
        }.firstOrNull { out -> runCatching { read(out) }.getOrNull() == expected }
            ?: throw IllegalArgumentException("POI can't be changed")
    }

    private fun read(text: String) = text.byteInputStream(Charsets.UTF_8).use { GpxParser.parse(it, NAME) }.waypoints

    /** Where the waypoints stand in [xml]; the one most likely meant ([index] of [count] read) comes first. */
    private fun blocks(xml: String, index: Int, count: Int): Sequence<IntRange> {
        val all = WPT.findAll(xml).map { it.range }.toList()
        val likely = all.getOrNull(index)?.takeIf { all.size == count } ?: return all.asSequence()
        return sequenceOf(likely) + all.filter { it != likely }
    }

    /** Sets the child element [tag] of a <wpt> [block] (null = removes it); a new one goes before the elements [behind]. */
    private fun setChild(block: String, tag: String, value: String?, behind: String): String {
        val element = value?.let { "<$tag>${escape(it)}</$tag>" }.orEmpty()
        val plain = mask(block)
        Regex("<$tag\\b[^>]*/>|<$tag\\b[\\s\\S]*?</$tag\\s*>").find(plain)?.let { return block.replaceRange(it.range, element) }
        if (element.isEmpty()) return block
        val open = plain.indexOf('>')
        if (plain.getOrNull(open - 1) == '/') return block.substring(0, open - 1).trimEnd() + ">" + element + "</wpt>" + block.substring(open + 1)
        val at = Regex("<($behind)\\b").find(plain, open)?.range?.first ?: plain.lastIndexOf("</")
        return block.substring(0, at) + element + block.substring(at)
    }

    /** [block] in the same length, but with comments, CDATA and the insides of links and extensions blanked out. */
    private fun mask(block: String): String = INSIDES.replace(block) { m ->
        val keep = m.groupValues.drop(1).maxOf { it.length }
        m.value.take(keep) + " ".repeat(m.value.length - keep)
    }

    private val WPT = Regex("<wpt\\b[^>]*/>\\r?\\n?|<wpt\\b[\\s\\S]*?</wpt>\\r?\\n?", RegexOption.IGNORE_CASE)

    private val INSIDES = Regex("()<!--[\\s\\S]*?-->|()<!\\[CDATA\\[[\\s\\S]*?]]>|(<link\\b)[\\s\\S]*?</link>|(<extensions\\b)[\\s\\S]*?</extensions>")

    /** What follows <name> and <sym> in the order GPX 1.1 asks for. */
    private const val BEHIND_SYM = "type|fix|sat|hdop|vdop|pdop|ageofdgpsdata|dgpsid|extensions"
    private const val BEHIND_NAME = "cmt|desc|src|link|sym|$BEHIND_SYM"

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
