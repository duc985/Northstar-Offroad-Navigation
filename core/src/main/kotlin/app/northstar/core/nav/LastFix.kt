package app.northstar.core.nav

/**
 * The last position the GPS really measured, for the emergency card. Never the middle of the map, a looked-at track or a
 * simulated ride: a rescue service would search in the wrong place. Kept over a restart ([LastFixKeeper]).
 */
data class LastFix(
    val lat: Double,
    val lon: Double,
    /** When it was measured (Unix time from the GPS). */
    val timeMillis: Long,
    val accuracyM: Double?,
    val altitudeM: Double?,
    /** Measured right after the GPS started, when it can be kilometers off whatever accuracy it claims ([GpsStart]). */
    val settling: Boolean,
    /** When it arrived on the monotonic clock; null = in an earlier run of the app. */
    val receivedAtMs: Long? = null,
) {
    /** The GPS delivers right now. */
    fun current(elapsedMs: Long): Boolean = receivedAtMs != null && elapsedMs - receivedAtMs in 0 until CURRENT_MS

    /**
     * How old it is. From the monotonic clock ([elapsedMs]) if it came in this run, else from the device's clock
     * ([clockMs]). Null = unknown: that clock is behind the fix, so it is wrong (tablets without a clock battery).
     */
    fun ageMs(clockMs: Long, elapsedMs: Long): Long? {
        receivedAtMs?.let { return (elapsedMs - it).coerceAtLeast(0) }
        val age = clockMs - timeMillis
        return if (age < -CLOCK_TOLERANCE_MS) null else age.coerceAtLeast(0)
    }

    /** One line for the preferences. */
    fun encode(): String = listOf(lat, lon, timeMillis, accuracyM ?: "", altitudeM ?: "", settling).joinToString(";")

    companion object {
        /** Without a new fix for longer than this the GPS is lost. */
        const val CURRENT_MS = 10_000L
        private const val CLOCK_TOLERANCE_MS = 60_000L

        /** Null for anything that is not a complete, possible position. */
        fun parse(text: String?): LastFix? {
            val f = text?.split(';')?.takeIf { it.size == 6 } ?: return null
            val lat = f[0].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
            val lon = f[1].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
            val time = f[2].toLongOrNull() ?: return null
            val settling = f[5].toBooleanStrictOrNull() ?: return null
            return LastFix(lat, lon, time, f[3].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }, f[4].toDoubleOrNull()?.takeIf { it.isFinite() }, settling)
        }

        /** "less than 1 min", "35 min", "3 h 20 min", "2 days": as long as the position is old. */
        fun ageText(ageMs: Long): String {
            val min = ageMs / 60_000
            return when {
                min < 1 -> "less than 1 min"
                min < 60 -> "$min min"
                min < 24 * 60 -> "${min / 60} h" + (min % 60).let { if (it == 0L) "" else " $it min" }
                min < 48 * 60 -> "1 day"
                else -> "${min / (24 * 60)} days"
            }
        }

        private val AGE = Regex("""(?:(\d{1,5}) days?|(\d{1,2}) h(?: (\d{1,2}) min)?|(?:less than )?(\d{1,2}) min)""")

        /** Reads [ageText] back (rounded as it is there), null for anything else. */
        fun parseAge(text: String): Long? {
            val (days, hours, min, only) = AGE.matchEntire(text)?.destructured ?: return null
            fun n(s: String) = s.toLongOrNull() ?: 0L
            return ((n(days) * 24 + n(hours)) * 60 + n(min) + n(only)) * 60_000
        }
    }
}

/**
 * It arrived just now ([elapsedMs]: monotonic clock). A lost GPS leaves the last fix in the navigation state for hours:
 * whatever happens "here" (a waypoint, the start of a route) needs a current one.
 */
fun GpsFix.isCurrent(elapsedMs: Long): Boolean = elapsedMs - receivedAtMs < LastFix.CURRENT_MS

/**
 * Takes every fix and keeps the last measured one; [save] gets it at most every [SAVE_MS] (the app may die at any moment:
 * crash, empty battery, ignition off) and with [flush]. [saved]: what [save] got in the last run.
 */
class LastFixKeeper(saved: String?, private val save: (String) -> Unit) {
    var last: LastFix? = LastFix.parse(saved)
        private set
    private val start = GpsStart()
    private var savedAt: Long? = null
    private var unsaved = false

    /** [altitudeM]: the plausible altitude (NavState.altitudeM). Simulated rides are not where the rider is. */
    fun onFix(fix: GpsFix, altitudeM: Double?) {
        if (fix.simulated) return
        start.update(fix.receivedAtMs)
        last = LastFix(fix.lat, fix.lon, fix.timeMillis, fix.accuracyM, altitudeM, start.settling, fix.receivedAtMs)
        unsaved = true
        val at = savedAt
        if (at == null || fix.receivedAtMs - at !in 0 until SAVE_MS) { savedAt = fix.receivedAtMs; flush() }
    }

    fun flush() {
        if (!unsaved) return
        last?.let { save(it.encode()) }
        unsaved = false
    }

    companion object { const val SAVE_MS = 10_000L }
}
