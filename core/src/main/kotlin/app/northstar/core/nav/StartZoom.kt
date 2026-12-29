package app.northstar.core.nav

/**
 * The very first ride with a map: no zoom is remembered yet, so the map opens as an overview of the whole map file
 * ([OVERVIEW]). That is good to look at until the position is known, but useless to ride by – and as auto-zoom is off by
 * default, it would stay there. Once the map follows the position it goes to [RIDING], a single time. A level the rider
 * chose or that was remembered is never touched.
 *
 * [remembered]: there is a zoom level from the last time.
 */
class StartZoom(remembered: Boolean) {
    /** The map still shows the overview nobody asked for. */
    private var open = !remembered

    /** The rider pressed a zoom button (or key): their level counts, also if it is the overview's. */
    fun chosen() { open = false }

    /**
     * The map follows the position at [level]: the level to go to instead, null = stay. Any other level than the overview's
     * was chosen with the fingers. With auto-zoom ([autoZoom]) that one decides.
     */
    fun following(level: Int, autoZoom: Boolean): Int? {
        if (!open) return null
        open = false
        return RIDING.takeIf { !autoZoom && level == OVERVIEW }
    }

    /** Whether [level] is worth remembering: the overview would come back at the next start as if the rider had chosen it. */
    fun remember(level: Int) = !open || level != OVERVIEW

    companion object {
        /** The whole map around its center. */
        const val OVERVIEW = 9
        /** Tracks and lanes are readable and the next junctions in view: the widest level of [AutoZoom]. */
        const val RIDING = 14
    }
}
