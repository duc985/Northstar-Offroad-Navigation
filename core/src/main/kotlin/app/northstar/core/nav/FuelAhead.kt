package app.northstar.core.nav

/** How the fuel range compares with the next fuel station on the track ahead. */
enum class FuelLevel { OK, TIGHT, SHORT }

/**
 * "Next fuel": the next station along the remaining track against the range. [marginKm] = range left over on
 * arrival there (or at the track's end when no station is ahead); negative = it doesn't reach.
 */
data class FuelAhead(val level: FuelLevel, val stationKm: Double?, val marginKm: Double, val toEndKm: Double?)

object FuelCheck {
    /** Less than this much range left on arrival at the station: tight. */
    const val RESERVE_KM = 30.0

    /**
     * [stationKm]: distance to the next station ahead (along the track + detour), null = none ahead.
     * [stationsKnown]: the map was searched for stations along the track (else "none ahead" means "not known yet").
     * [remainingKm]: rest of the track. Null when there is nothing to say (no track, nothing known).
     */
    fun check(rangeKm: Double, stationKm: Double?, remainingKm: Double?, stationsKnown: Boolean, reserveKm: Double = RESERVE_KM): FuelAhead? {
        if (!rangeKm.isFinite()) return null
        if (stationKm != null && stationKm.isFinite()) {
            val margin = rangeKm - stationKm
            val level = when {
                margin < 0 -> FuelLevel.SHORT
                margin < reserveKm -> FuelLevel.TIGHT
                else -> FuelLevel.OK
            }
            return FuelAhead(level, stationKm, margin, remainingKm)
        }
        if (!stationsKnown || remainingKm == null || !remainingKm.isFinite()) return null
        // No station on the rest of the track: the range has to reach its end
        val margin = rangeKm - remainingKm
        val level = when {
            margin < 0 -> FuelLevel.SHORT
            margin < reserveKm -> FuelLevel.TIGHT
            else -> FuelLevel.OK
        }
        return FuelAhead(level, null, margin, remainingKm)
    }
}
