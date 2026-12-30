package app.northstar.core.nav

import app.northstar.core.route.RouteStep

/** Something on the way the rider is told about: a curve, a roundabout or a turn of the route, [distanceM] away. */
sealed interface Hint { val distanceM: Double }

data class CurveHint(val curve: Curve, override val distanceM: Double) : Hint

/** [exit]: null if it isn't known for sure. [street]: the road taken there, if the router names it. */
data class RoundaboutHint(val pass: RoundaboutPass, val exit: Int?, override val distanceM: Double, val street: String? = null) : Hint

data class TurnHint(val step: RouteStep, override val distanceM: Double) : Hint

/** What comes [next] and what comes after it: the distance of [then] counts from [next] on (from the rider once that is reached). */
data class Hints(val next: Hint, val then: Hint?) {
    companion object {
        /**
         * On a followed track: its curves and roundabouts in the order they come. [round] comes first only when it is near enough
         * to be shown ([RoundaboutNotice]); as the hint after next every roundabout counts.
         */
        fun onTrack(doneM: Double, curve: CurveAhead?, round: RoundaboutAhead?, curves: List<Curve>, passes: List<RoundaboutPass>): Hints? {
            val first = round?.takeIf { it.isFirst(curve) }
            val next = first?.let { RoundaboutHint(it.pass, it.pass.exit, it.distanceM) } ?: curve?.let { CurveHint(it.curve, it.distanceM) } ?: return null
            val at = first?.pass?.startM ?: curve!!.curve.startM
            val from = maxOf(doneM, at)
            // Before a roundabout the next curve is the one behind it
            val nextCurve = if (first != null) curve?.curve else curves.getOrNull(curves.indexOfFirst { it === curve!!.curve } + 1)
            val nextPass = passes.firstOrNull { it.startM > at && it !== first?.pass }
            val then = when {
                nextPass != null && (nextCurve == null || nextPass.startM < nextCurve.startM) -> RoundaboutHint(nextPass, nextPass.exit, (nextPass.startM - from).coerceAtLeast(0.0))
                nextCurve != null -> CurveHint(nextCurve, (nextCurve.startM - from).coerceAtLeast(0.0))
                else -> null
            }
            return Hints(next, then)
        }
    }
}
