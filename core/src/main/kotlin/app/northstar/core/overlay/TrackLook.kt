package app.northstar.core.overlay

/**
 * How a track of a color is drawn: a line on a wider edge. The edge is white, which sets the strong colors apart from
 * the map. A light color (yellow) would look like one of the map's yellow roads with it: its edge is dark. At night
 * ([NightLook]) the filter would turn a light line nearly black, so it is drawn in the color that comes out light.
 */
object TrackLook {
    const val LIGHT_EDGE = 0xFFFFFFFF.toInt()
    const val DARK_EDGE = 0xFF212121.toInt()
    /** The followed track and route: a strong blue. */
    const val FOLLOWED = 0xFF1F5BFF.toInt()
    /**
     * What is drawn for it at night, to look as by day: a dark blue on a light edge. The filter would turn [FOLLOWED] into
     * a pale light blue (5A8DFF) on black; this one comes out as 3968C9 (the exact blue of the day is out of the filter's
     * reach), and [NIGHT_LIGHT_EDGE] as the light edge, which sets the dark line apart from the dark map.
     */
    private const val FOLLOWED_NIGHT = 0xFF558CFF.toInt()
    private const val NIGHT_LIGHT_EDGE = 0xFF000000.toInt()
    /** Perceived brightness (0–255) from which a color counts as light: yellow does, orange, green and cyan don't. */
    private const val LIGHT_FROM = 170

    fun isLight(argb: Int): Boolean =
        (299 * (argb shr 16 and 255) + 587 * (argb shr 8 and 255) + 114 * (argb and 255)) / 1000 >= LIGHT_FROM

    /** Line color at [opacity] (0–255), before the night filter. */
    fun line(argb: Int, night: Boolean, opacity: Int = 255): Int = when {
        // Its light edge lies under the line too: see-through like the others it would turn the blue pale
        night && argb == FOLLOWED -> withOpacity(FOLLOWED_NIGHT, covering(opacity))
        !isLight(argb) -> withOpacity(argb, opacity)
        // A bit darker than wanted: the filter makes light colors pale, this way it still shows yellow, not beige
        night -> withOpacity(NightLook.counter(darker(argb)), opacity)
        // The dark edge lies under the line too: a see-through yellow would turn olive, so it covers more
        else -> withOpacity(argb, covering(opacity))
    }

    /** At night the filter turns the white edge black, which is right for every line that is light then: all but [FOLLOWED]. */
    fun edge(argb: Int, night: Boolean, opacity: Int = 255): Int = withOpacity(
        when {
            night && argb == FOLLOWED -> NIGHT_LIGHT_EDGE
            !night && isLight(argb) -> DARK_EDGE
            else -> LIGHT_EDGE
        },
        opacity,
    )

    /** More than [opacity], so that the edge below shows through less; 255 stays 255. */
    private fun covering(opacity: Int) = 255 - (255 - opacity) * (255 - opacity) / 255

    private fun withOpacity(argb: Int, opacity: Int) = (argb and 0x00FFFFFF) or (((argb ushr 24) * opacity / 255) shl 24)

    private fun darker(argb: Int): Int {
        fun part(shift: Int) = (argb shr shift and 255) * 4 / 5 shl shift
        return (argb and 0xFF000000.toInt()) or part(16) or part(8) or part(0)
    }
}
