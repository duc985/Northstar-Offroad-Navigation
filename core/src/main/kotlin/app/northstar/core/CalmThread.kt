package app.northstar.core

/**
 * Tells from regular ticks when a thread has worked off its pile: a tick that comes late means that something long was in the
 * way. Used at the start of the app, where one step of building the screen can take seconds on a slow device.
 */
class CalmThread(private val startMs: Long) {
    private var due = startMs + TICK_MS
    private var onTime = 0
    /** End of the last really long step. */
    private var longAt = startMs

    /** A tick asked for [TICK_MS] ahead came at [nowMs]. True = go on now, false = ask for another tick. */
    fun tick(nowMs: Long): Boolean {
        val late = nowMs - due
        due = nowMs + TICK_MS
        onTime = if (late < TICK_MS) onTime + 1 else 0
        if (late >= STUTTER_MS) longAt = nowMs
        // A device that always stutters a little must not wait forever, and in the end even one that never gets through
        return onTime >= CALM_TICKS || nowMs - longAt >= ENOUGH_MS || nowMs - startMs >= LIMIT_MS
    }

    companion object {
        const val TICK_MS = 150L
        private const val CALM_TICKS = 2
        private const val ENOUGH_MS = 5_000L
        private const val STUTTER_MS = 1_000L
        private const val LIMIT_MS = 90_000L
    }
}
