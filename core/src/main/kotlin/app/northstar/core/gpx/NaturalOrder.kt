package app.northstar.core.gpx

/**
 * Name order for the track list: digits before letters, letter case ignored, and numbers by value – "Day 2" before
 * "Day 10" (as people number their tracks, not as a computer sorts characters).
 */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0; var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]; val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val ei = digitsEnd(a, i); val ej = digitsEnd(b, j)
                val na = a.substring(i, ei).trimStart('0'); val nb = b.substring(j, ej).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb); if (c != 0) return c
                i = ei; j = ej
            } else {
                val c = rank(ca).compareTo(rank(cb)).takeIf { it != 0 } ?: ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++; j++
            }
        }
        return (a.length - i).compareTo(b.length - j).takeIf { it != 0 } ?: a.compareTo(b)
    }

    /** Spaces and signs first, then digits, then letters. */
    private fun rank(c: Char) = when { c.isDigit() -> 1; c.isLetter() -> 2; else -> 0 }

    private fun digitsEnd(s: String, from: Int): Int { var k = from; while (k < s.length && s[k].isDigit()) k++; return k }
}
