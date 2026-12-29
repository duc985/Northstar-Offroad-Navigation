package app.northstar.core

/** The pages "Home" goes through: in portrait all of them below the map, in landscape only [RIDE] and [APPS] (fuel is on the riding dashboard). */
enum class HomePage {
    RIDE, FUEL, APPS;

    /** What is shown: without the apps dashboard (turned off meanwhile) there is no such page. */
    fun shown(apps: Boolean): HomePage = if (this == APPS && !apps) RIDE else this

    /** The next page for a press of "Home". */
    fun next(apps: Boolean, upright: Boolean): HomePage {
        val pages = pages(apps, upright)
        return pages[(pages.indexOf(shown(apps)).coerceAtLeast(0) + 1) % pages.size]
    }

    companion object {
        fun pages(apps: Boolean, upright: Boolean): List<HomePage> =
            entries.filter { it == RIDE || (it == FUEL && upright) || (it == APPS && apps) }
    }
}

/**
 * How the dashboard divides the screen in portrait, all in dp: the map on top, below it a strip (speed, curve, engine),
 * one of the [HomePage]s and the button bar. Same heights on every page, so the map never jumps.
 * [narrow]: phones – fields one below the other, fewer and lower buttons.
 */
data class UprightLayout(val narrow: Boolean, val map: Float, val strip: Float, val page: Float, val bar: Float) {
    companion object {
        const val GAP = 8f
        /** Space above and below the buttons of the bar. */
        const val BAR_PADDING = 6f
        /** From this width on the fields fit side by side and the bar has room for seven buttons. */
        const val WIDE_FROM = 520f
        /** Below this the figures no longer fit into the strip. */
        const val MIN_WIDTH = 350f
        /** The page's text follows the system font size up to this; key figures are large already, and the map needs its room. */
        const val MAX_FONT_WIDE = 1.3f
        const val MAX_FONT_NARROW = 1.15f
        private const val MIN_MAP = 240f

        /**
         * [width] and [height]: the room below the status line, [bottomInset] of it belongs to the system's navigation bar.
         * Null = not upright, or too little room for a map worth its name: then the map with its button bar.
         */
        fun of(width: Float, height: Float, bottomInset: Float, fontScale: Float): UprightLayout? {
            if (height <= width || width < MIN_WIDTH) return null
            val narrow = width < WIDE_FROM
            val font = fontScale.coerceIn(1f, if (narrow) MAX_FONT_NARROW else MAX_FONT_WIDE) - 1f
            val strip = if (narrow) 92f else 112f
            val page = (if (narrow) 282f else 276f) * (1f + 0.5f * font)
            val bar = (if (narrow) 64f else 72f) + 2 * BAR_PADDING + bottomInset
            val map = height - bar - page - strip - 3 * GAP
            return if (map < MIN_MAP) null else UprightLayout(narrow, map, strip, page, bar)
        }
    }
}
