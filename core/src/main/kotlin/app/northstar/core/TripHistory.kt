package app.northstar.core

import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What happened to the trip meters: the values read at every start of the app, every reset, every loaded settings file.
 * Kept apart from the trips themselves, so that a trip that is 0 without a reset shows, and why: the file was gone, could
 * not be read, or really said 0.
 */
class TripHistory(private val file: File) {
    /** [LOADED]: a settings file replaced the trips; only up to 0.7.6.1, but the rider's history can still hold it. */
    enum class Kind { START, RESET, LOADED }

    /**
     * [trip1Km], [trip2Km]: as they are afterwards. [was1Km], [was2Km]: before a reset. For a start, [found]: the trips were
     * in the storage, and [bytes]: size of their file before it was read (0 = no file, -1 = not known).
     */
    data class Entry(
        val timeMs: Long, val kind: Kind, val trip1Km: Double, val trip2Km: Double,
        val was1Km: Double = trip1Km, val was2Km: Double = trip2Km, val found: Boolean = true, val bytes: Long = -1,
    )

    /** Oldest first. Lines that are damaged are left out. */
    @Synchronized
    fun entries(): List<Entry> = runCatching { file.readLines() }.getOrDefault(emptyList()).mapNotNull(::parse)

    /** On the disk before it returns; the older lines stay whole whatever happens meanwhile. */
    @Synchronized
    fun add(e: Entry) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write((entries() + e).takeLast(KEEP).joinToString("\n", transform = ::line).toByteArray())
            out.fd.sync()
        }
        tmp.renameTo(file)
    }

    companion object {
        const val KEEP = 60
        /** The trips are saved as 32-bit numbers. */
        private const val ROUNDING_KM = 0.01
        private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.US)

        /** At this start a trip was lower than [before], though nobody had reset it. */
        fun lost(before: Entry?, e: Entry): Boolean =
            e.kind == Kind.START && before != null && (e.trip1Km < before.trip1Km - ROUNDING_KM || e.trip2Km < before.trip2Km - ROUNDING_KM)

        /** One line for the rider, e.g. "1 Jan 09:29 · Start: Trip 1 4.2 km, Trip 2 0.0 km". */
        fun text(e: Entry, before: Entry?, units: UnitFormat, zone: ZoneId = ZoneId.systemDefault()): String {
            fun km(v: Double) = units.distance(v * 1000, 1)
            val both = "Trip 1 ${km(e.trip1Km)}, Trip 2 ${km(e.trip2Km)}"
            val what = when (e.kind) {
                Kind.START -> "Start: $both"
                Kind.LOADED -> "Settings loaded: $both"
                Kind.RESET -> "Reset: " + listOfNotNull(
                    "Trip 1 was ${km(e.was1Km)}".takeIf { e.was1Km > e.trip1Km }, "Trip 2 was ${km(e.was2Km)}".takeIf { e.was2Km > e.trip2Km },
                ).ifEmpty { listOf("already 0") }.joinToString(", ")
            }
            val lost = if (lost(before, e)) "\nLower than before without a reset. " + when {
                e.found -> "The saved value was lower."
                e.bytes == 0L -> "The saved values were gone."
                else -> "The saved values could not be read (${e.bytes} bytes)."
            } else ""
            return "${DAY.format(Instant.ofEpochMilli(e.timeMs).atZone(zone))} ${units.clock(e.timeMs, zone)} · $what$lost"
        }

        private fun line(e: Entry) = listOf(e.timeMs, e.kind, e.trip1Km, e.trip2Km, e.was1Km, e.was2Km, e.found, e.bytes).joinToString(";")

        private fun parse(line: String): Entry? = runCatching {
            val p = line.split(';')
            fun km(i: Int) = p[i].toDouble().also { require(it.isFinite()) }
            Entry(p[0].toLong(), Kind.valueOf(p[1]), km(2), km(3), km(4), km(5), p[6].toBooleanStrict(), p[7].toLong())
        }.getOrNull()
    }
}
