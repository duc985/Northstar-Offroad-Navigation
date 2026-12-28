package app.northstar.core

/** How many of [count] equally wide buttons stand side by side, so that no label is cut on a narrow screen or with a large font. */
object ButtonRows {
    /**
     * [widest]: width the longest label needs with its button, [gap] between two buttons, [width] of the row, [max] per row.
     * Where not all fit in one row the rows are filled evenly: four buttons as 2 + 2, not 3 + 1.
     */
    fun columns(count: Int, widest: Int, gap: Int, width: Int, max: Int = count): Int {
        if (count <= 1) return 1
        val fit = ((width + gap) / (widest + gap).coerceAtLeast(1)).coerceIn(1, minOf(count, max))
        val rows = (count + fit - 1) / fit
        return (count + rows - 1) / rows
    }
}
