package app.northstar.core

/**
 * What the one "Reset" button of the fuel panel sets back: the trip meters the rider marked – only those – or, with
 * none marked, the tank.
 */
data class TripMarks(val trips: Set<Int> = emptySet()) {
    /** Nothing marked: "Reset" is for the tank. */
    val tank: Boolean get() = trips.isEmpty()

    operator fun contains(trip: Int) = trip in trips

    /** A tap on trip [trip]: marks it, or takes the mark away. */
    fun toggled(trip: Int) = TripMarks(if (trip in trips) trips - trip else trips + trip)

    /** On the button, so that it always says what it is about to reset. */
    val label: String get() = if (tank) "Reset" else "Reset Trip " + trips.sorted().joinToString(" + ")

    companion object {
        /** A forgotten mark goes away: the next "Reset", at the fuel station, is for the tank again. */
        const val FORGET_MS = 15_000L
    }
}
