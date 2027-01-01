package app.northstar.core.gpx

import java.text.Normalizer

/**
 * File names made from the name of a track or from a file of another app. Letters of every alphabet stay ("Prüf Straße");
 * replaced is what storage cards, Windows or cloud drives refuse, and what has a meaning in the stored lists
 * (`#` in track keys, tabs and line breaks).
 */
object GpxFileName {

    /** Android allows 255 bytes for a whole file name; the rest is for " clean", " (2)" and ".gpx". */
    private const val MAX_BYTES = 200

    private val REPLACED = Regex("[^\\p{L}\\p{M}\\p{N}._ -]")

    /** [name] (without extension) as a file name without extension; [fallback] if nothing of it is left. Never a hidden file. */
    fun base(name: String, fallback: String): String {
        // One way to write "ü": other systems send it as "u" plus dots, which would be another file
        val clean = Normalizer.normalize(name, Normalizer.Form.NFC).replace(REPLACED, "_").trimStart { it == '.' || it == ' ' }
        return shorten(clean).trim().ifEmpty { fallback }
    }

    private fun shorten(s: String): String {
        var bytes = 0
        var end = 0
        while (end < s.length) {
            val c = s.codePointAt(end)
            bytes += when { c < 0x80 -> 1; c < 0x800 -> 2; c < 0x10000 -> 3; else -> 4 }
            if (bytes > MAX_BYTES) break
            end += Character.charCount(c)
        }
        return s.substring(0, end)
    }
}
