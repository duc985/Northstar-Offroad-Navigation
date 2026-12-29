package app.northstar.core.mesh

import app.northstar.core.Coordinates
import app.northstar.core.GeoPoint
import app.northstar.core.nav.LastFix

/**
 * "Breakdown / help!" with the place in the text itself: "Breakdown / help! 30.12345, -40.54321 (3 h 20 min old) [ns:sos]".
 * A text and not a position packet, because receivers take that one as the position of right now. The Meshtastic app shows
 * the whole text; a Northstar that doesn't know the place yet finds its tag at the end and shows the message as before.
 */
object HelpMessage {
    /** The place in a received message; [ageMs] when it was sent, null = the sender didn't know. */
    data class Place(val point: GeoPoint, val ageMs: Long?, /** From the first seconds after the GPS start. */ val uncertain: Boolean)

    private const val UNCERTAIN = "may be far off"
    private const val UNKNOWN_AGE = "age unknown"
    private val PLACE = Regex("""(-?\d{1,2}\.\d{5}), (-?\d{1,3}\.\d{5})(?: \(([^()]{1,60})\))? \[ns:sos]\s*$""")

    /** [fix]: the last one measured, null = none known; [current]: the GPS delivers right now, else [ageMs] old (null = unknown). */
    fun text(fix: LastFix?, current: Boolean, ageMs: Long?): String {
        if (fix == null) return QuickStatus.HELP.message()
        val notes = listOfNotNull(
            if (current) null else ageMs?.let { "${LastFix.ageText(it)} old" } ?: UNKNOWN_AGE,
            UNCERTAIN.takeIf { fix.settling },
        )
        val place = Coordinates.decimal(fix.lat, fix.lon) + if (notes.isEmpty()) "" else notes.joinToString(", ", " (", ")")
        return "${QuickStatus.HELP.text} $place [ns:${QuickStatus.HELP.tag}]"
    }

    /** Null without a complete, possible place: anyone on the channel can send anything. */
    fun place(text: String): Place? {
        val m = PLACE.find(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
        val lon = m.groupValues[2].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
        val notes = m.groupValues[3].split(", ").filter { it.isNotEmpty() }
        val uncertain = UNCERTAIN in notes
        val age = (notes - UNCERTAIN).singleOrNull()
        // Notes of a later version: the place still helps, but not as a current one
        val ageMs = if (notes.all { it == UNCERTAIN }) 0L else age?.removeSuffix(" old")?.let(LastFix::parseAge)
        return Place(GeoPoint(lat, lon), ageMs, uncertain)
    }
}
