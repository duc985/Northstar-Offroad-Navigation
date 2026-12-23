package app.northstar.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How far the position on the emergency card can be trusted. */
enum class PositionTrust {
    /** The GPS delivers right now. */
    CURRENT,
    /** The last real fix; the GPS signal is gone since then. */
    LAST_FIX,
    /** Only the saved middle of the map: a hint, the rider may be somewhere else. */
    MAP_ONLY,
}

/**
 * The emergency card's position as a text to send. Every line works without the map link (an SMS over a weak signal,
 * a receiver without mobile data). Only plain ASCII: "±" or "°" could switch an SMS to an encoding with 70 instead of
 * 160 characters and split it into several.
 */
object EmergencyMessage {
    /**
     * Both numbers with their region, never a guess from the position or the device: a wrong single number would be
     * worse than two.
     */
    const val NUMBERS = "Emergency number: 112 in Europe · 911 in USA, Canada, Mexico"

    private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.US)

    /** [fixTimeMs] and [accuracyM] belong to the GPS fix; without one ([PositionTrust.MAP_ONLY]) they are ignored. */
    fun text(
        lat: Double, lon: Double, trust: PositionTrust, fixTimeMs: Long? = null, accuracyM: Double? = null,
        format: UnitFormat = units, zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val accuracy = accuracyM?.let { ", accuracy ${format.heightText(it)}" }.orEmpty()
        val clock = fixTimeMs?.let { format.clock(it, zone) }
        val day = fixTimeMs?.let { DAY.format(Instant.ofEpochMilli(it).atZone(zone)) }
        val source = when (trust) {
            PositionTrust.CURRENT -> "GPS ${clock.orEmpty()}".trim() + accuracy
            PositionTrust.LAST_FIX -> "NO GPS NOW. Last GPS fix ${listOfNotNull(day, clock).joinToString(" ")}".trim() + accuracy
            PositionTrust.MAP_ONLY -> "NO GPS FIX. Last map position, may be wrong"
        }
        return listOf(
            "SOS - my position:",
            Coordinates.decimal(lat, lon),
            "Plus Code ${Coordinates.plusCode(lat, lon)}",
            source,
            mapLink(lat, lon),
        ).joinToString("\n")
    }

    /** Google's documented link format: opens the Maps app or the browser on any phone. Only the receiver goes online. */
    fun mapLink(lat: Double, lon: Double): String =
        "https://www.google.com/maps/search/?api=1&query=" + String.format(Locale.US, "%.5f,%.5f", lat, lon)
}
