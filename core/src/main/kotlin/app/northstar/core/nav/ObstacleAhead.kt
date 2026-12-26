package app.northstar.core.nav

/** An obstacle of the followed track seen from the rider: [aheadM] along the track (negative = behind) and the [next] ones after it. */
data class ObstacleAhead(val aheadM: Double, val next: List<Ahead<Obstacle>>)

/**
 * Where [obstacle] is for a rider at [alongM]; null if it isn't on the track. A track that passes it twice: the next pass
 * still ahead counts, otherwise the last one.
 */
fun List<OnTrack<Obstacle>>.seenFrom(obstacle: Obstacle, alongM: Double, reversed: Boolean, count: Int = 3): ObstacleAhead? {
    fun ahead(o: OnTrack<Obstacle>) = if (reversed) alongM - o.alongM else o.alongM - alongM
    val passes = filter { it.item == obstacle }.map(::ahead)
    val here = passes.filter { it >= 0 }.minOrNull() ?: passes.maxOrNull() ?: return null
    val next = map { Ahead(it.item, ahead(it), it.offsetM) }.filter { it.distanceM > maxOf(here, 0.0) + 1 }
    return ObstacleAhead(here, next.sortedBy { it.distanceM }.take(count))
}
