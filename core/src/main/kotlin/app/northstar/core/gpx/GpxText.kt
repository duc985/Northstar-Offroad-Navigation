package app.northstar.core.gpx

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/**
 * The text of a GPX file, for changes that keep the rest of it as it is ([GpxRename], [PoiFile]). Older programs write
 * Latin-1: read as UTF-8 their umlauts would be lost, and the changed file goes into the rider's sync folder too.
 */
object GpxText {
    private val DECLARED = Regex("""^\s*<\?xml\b[^>]*?\bencoding\s*=\s*["']([A-Za-z][A-Za-z0-9._-]*)["']""")

    /**
     * [bytes] in the encoding the file states, as the parser reads it (UTF-8 if it states none). The text is meant to be
     * written as UTF-8 and says so. Throws if the bytes don't fit the encoding: refused rather than damaged.
     */
    fun decode(bytes: ByteArray): String {
        val wide = when {
            bytes.startsWith(0xFE, 0xFF) -> Charsets.UTF_16BE
            bytes.startsWith(0xFF, 0xFE) -> Charsets.UTF_16LE
            else -> null
        }
        val head = String(bytes, 0, minOf(bytes.size, HEAD_BYTES), wide ?: Charsets.ISO_8859_1).removePrefix("\uFEFF").removePrefix(UTF8_BOM)
        val stated = DECLARED.find(head)?.groupValues?.get(1)
        val charset = wide ?: stated?.let(::charset) ?: Charsets.UTF_8
        val text = try {
            charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (e: CharacterCodingException) {
            throw IllegalArgumentException("the text is not ${charset.name()}", e)
        }
        if (charset == Charsets.UTF_8) return text
        val m = DECLARED.find(text) ?: return text
        return text.replaceRange(m.groups[1]!!.range, "UTF-8")
    }

    private fun charset(name: String): Charset =
        runCatching { Charset.forName(name) }.getOrElse { throw IllegalArgumentException("unknown encoding $name", it) }

    private fun ByteArray.startsWith(a: Int, b: Int) = size >= 2 && this[0] == a.toByte() && this[1] == b.toByte()

    private const val HEAD_BYTES = 512
    /** The UTF-8 byte order mark, read as Latin-1. */
    private const val UTF8_BOM = "\u00EF\u00BB\u00BF"
}
