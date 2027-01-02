package app.northstar.core.route

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * How curvy a road is while a router walks along it ("Prefer curvy roads"): the degrees of its bends, fading over the last few
 * hundred meters. The router adds each stretch between two points of the road with [after] and asks [straightness] for its price.
 */
object Curviness {
    /** Bends count this long: the straight between two hairpins still belongs to a curvy road. */
    private const val MEMORY_M = 400.0
    /** From here on a road can't get any better: about one tight bend every 300 m. */
    private const val FULL_DEG_PER_KM = 300.0
    /** Wider than this it is ridden like a straight, or the line on the map is only a little uneven. */
    private const val MAX_RADIUS_M = 250.0
    /** One sharp corner is a turn in the line, not a whole series of bends. */
    private const val MAX_CORNER_DEG = 60.0

    /** [bends] so far (0 at the start), after a corner of [angleDeg] between a stretch of [beforeM] and the next of [lengthM]. */
    fun after(bends: Double, angleDeg: Double, beforeM: Double, lengthM: Double): Double {
        val angle = abs(angleDeg)
        val bend = angle > 0 && (beforeM + lengthM) / 2 / Math.toRadians(angle) < MAX_RADIUS_M
        return (bends + if (bend) min(angle, MAX_CORNER_DEG) else 0.0) * exp(-lengthM / MEMORY_M)
    }

    /** 1 = a straight road, 0 = as curvy as it gets. */
    fun straightness(bends: Double): Double = 1 - min(1.0, bends / MEMORY_M * 1000 / FULL_DEG_PER_KM)
}
