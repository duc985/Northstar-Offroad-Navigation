package app.northstar.core.remote

/**
 * One frame step per deflection of the joystick: after a step the stick has to be back in the middle before the next one
 * counts. Holding it, or rolling it from one direction to another, moves nothing – otherwise the frame races over the buttons.
 */
class StickGate {
    /** Directions pushed now → the last "down" seen for it (keyboard auto repeat included). */
    private val held = mutableMapOf<RemoteButton, Long>()
    private var centeredAt: Long? = null

    /** True = this "down" is a new deflection out of the middle. */
    fun press(direction: RemoteButton, nowMs: Long): Boolean {
        held.values.removeAll { nowMs - it >= RemoteInput.MAX_HOLD_MS }
        val lastDown = held[direction]
        // The same direction again long after its last "down": its release got lost (e.g. in another window)
        if (lastDown != null && nowMs - lastDown > RemoteInput.AUTO_REPEAT_GAP_MS) held.clear()
        val rested = centeredAt.let { it == null || nowMs - it >= REST_MS }
        val step = held.isEmpty() && rested
        held[direction] = nowMs
        return step
    }

    fun release(direction: RemoteButton, nowMs: Long) {
        if (held.remove(direction) != null && held.isEmpty()) centeredAt = nowMs
    }

    companion object {
        /** So long the stick must rest in the middle: let go, it can swing past it and touch the other side. */
        const val REST_MS = 80L
    }
}
