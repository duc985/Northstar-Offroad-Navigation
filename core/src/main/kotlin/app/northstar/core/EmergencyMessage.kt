package app.northstar.core

import app.northstar.core.nav.LastFix
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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

    private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

    /** "23 Dec 2025": the day an old position was measured. */
    fun day(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String = DAY.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    /** "3 h 20 min old"; without a trustworthy clock "age unknown". */
    fun ageText(ageMs: Long?): String = ageMs?.let { "${LastFix.ageText(it)} old" } ?: "age unknown"

    /** [current]: the GPS delivers right now. Else [ageMs] tells how old [fix] is (null = unknown). */
    fun text(fix: LastFix, current: Boolean, ageMs: Long?, format: UnitFormat = units, zone: ZoneId = ZoneId.systemDefault()): String {
        val accuracy = fix.accuracyM?.let { ", accuracy ${format.heightText(it)}" }.orEmpty()
        val clock = format.clock(fix.timeMillis, zone)
        return listOfNotNull(
            if (current) "SOS - my position:" else "SOS - my last known position:",
            Coordinates.decimal(fix.lat, fix.lon),
            "Plus Code ${Coordinates.plusCode(fix.lat, fix.lon)}",
            if (current) "GPS $clock$accuracy" else "NO GPS NOW. Last GPS fix ${day(fix.timeMillis, zone)} $clock (${ageText(ageMs)})$accuracy",
            "GPS just started, may be far off".takeIf { fix.settling },
            mapLink(fix.lat, fix.lon),
        ).joinToString("\n")
    }

    /** Google's documented link format: opens the Maps app or the browser on any phone. Only the receiver goes online. */
    fun mapLink(lat: Double, lon: Double): String =
        "https://www.google.com/maps/search/?api=1&query=" + String.format(Locale.US, "%.5f,%.5f", lat, lon)
}
