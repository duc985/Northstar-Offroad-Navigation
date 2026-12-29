package app.northstar.core.nav

/**
 * When the map goes back to the rider by itself. Moved by hand: after the time from the settings. Showing something the
 * rider asked for (a track, a POI, a search result): never while standing – there is time to look at it – and only after
 * a longer while of riding without a touch.
 */
object MapReturn {
    /** From this speed on it is riding, not GPS noise or pushing the bike. */
    const val RIDING_MPS = 3.0
    private const val RIDING_MS = 30_000L

    /** Whether time counts now; if not, the countdown starts again. */
    fun counts(viewing: Boolean, speedMps: Double) = !viewing || speedMps >= RIDING_MPS

    /** [settingMs]: "Crosshair off after", 0 = off. */
    fun isDue(viewing: Boolean, settingMs: Long, untouchedMs: Long) =
        settingMs > 0 && untouchedMs >= if (viewing) maxOf(settingMs, RIDING_MS) else settingMs
}
