package app.northstar.core

/** Index of the first of [heights] that fits between the [top] and the [bottom] cards with [gap] to each of them (none of them there = 0 high); null = none. */
fun firstFit(heights: List<Int>, total: Int, top: Int, bottom: Int, gap: Int): Int? {
    val room = total - (if (top > 0) top + gap else 0) - (if (bottom > 0) bottom + gap else 0)
    return heights.indexOfFirst { it <= room }.takeIf { it >= 0 }
}
