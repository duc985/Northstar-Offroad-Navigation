package app.northstar.core.nav

import app.northstar.core.UnitFormat
import app.northstar.core.units
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The fuel warning as a card of its own: the range just about reaches the next station on the track, or doesn't. Null while
 * there is enough, and for a track without a station as long as the range reaches its end. [detourM]: the way off the track to the station, already part of what is spare or short.
 */
data class FuelNotice(val level: FuelLevel, val station: String?, val distanceM: Double?, val detourM: Double, val marginKm: Double) {
    val short: Boolean get() = level == FuelLevel.SHORT

    fun title(): String = if (distanceM == null) "No fuel on track" else "Fuel on track"

    /** "16 km spare" / "7 km short", never more than there is: spare is rounded down, short up. */
    fun margin(u: UnitFormat = units): String {
        val m = u.fromKm(marginKm)
        val text = if (marginKm < 0) "${ceil(-m).toInt()} ${u.distanceUnit} short" else "${floor(m).toInt()} ${u.distanceUnit} spare"
        return if (distanceM == null) "$text at end" else text
    }

    companion object {
        /** [station]: the next one on the track, as [ahead] was reckoned with. [onTheWay]: the rider is heading for it, so only a range that doesn't reach it is news. */
        fun of(ahead: FuelAhead?, station: Ahead<FuelStation>?, onTheWay: Boolean = false): FuelNotice? {
            if (ahead == null || ahead.level == FuelLevel.OK || onTheWay && ahead.level != FuelLevel.SHORT) return null
            // Otherwise the last kilometers of every track would warn
            if (station == null && ahead.level != FuelLevel.SHORT) return null
            return FuelNotice(ahead.level, station?.item?.name, station?.distanceM, station?.offsetM ?: 0.0, ahead.marginKm)
        }
    }
}
