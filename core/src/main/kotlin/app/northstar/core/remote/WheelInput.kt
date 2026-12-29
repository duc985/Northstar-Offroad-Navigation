package app.northstar.core.remote

/** What a turning wheel can do: the BMW Wonder Wheel through a WunderLINQ. [LONG_LEFT] / [LONG_RIGHT] are keys of their own. */
enum class WheelKey { TURN_UP, TURN_DOWN, LEFT, RIGHT, LONG_LEFT, LONG_RIGHT }

/** What a movement of the wheel does. */
enum class WheelAction { ZOOM_IN, ZOOM_OUT, SHOW_FRAME, NEXT, PREVIOUS, PRESS, BACK, COMPASS, MY_POSITION, LEAVE_APP }

/**
 * The BMW Wonder Wheel through a WunderLINQ. Its default mode sends keyboard keys: turning = arrow up/down, pushed left/right =
 * arrow left/right, held left = Escape, held right = Enter. Unlike a joystick it only knows two directions and is turned
 * quickly, so every click counts (no rest in the middle as in [StickGate]) and one movement moves the frame button by button.
 */
object WheelInput {
    /** The movement behind a button of the key map (a taught key counts, [RemoteKeyMap]); null = no movement of the wheel. */
    fun keyOf(button: RemoteButton): WheelKey? = when (button) {
        RemoteButton.UP -> WheelKey.TURN_UP
        RemoteButton.DOWN -> WheelKey.TURN_DOWN
        RemoteButton.LEFT -> WheelKey.LEFT
        RemoteButton.RIGHT -> WheelKey.RIGHT
        RemoteButton.B -> WheelKey.LONG_LEFT
        RemoteButton.A -> WheelKey.LONG_RIGHT
        else -> null
    }

    /** With the wheel every other remote is off: only its movements count, and functions the rider taught it. The zoom rocker belongs to another remote. */
    fun uses(button: RemoteButton): Boolean = button != RemoteButton.ZOOM_IN && button != RemoteButton.ZOOM_OUT

    /**
     * The same keys and much the same meaning as in the MyRoute-app, so nothing has to be switched between the two.
     * [onButtons]: a frame, menu or dialog is open, the wheel works on its buttons; otherwise on the map.
     */
    fun action(key: WheelKey, onButtons: Boolean): WheelAction = when (key) {
        WheelKey.TURN_UP -> if (onButtons) WheelAction.PREVIOUS else WheelAction.ZOOM_IN
        WheelKey.TURN_DOWN -> if (onButtons) WheelAction.NEXT else WheelAction.ZOOM_OUT
        WheelKey.LEFT -> if (onButtons) WheelAction.BACK else WheelAction.SHOW_FRAME
        WheelKey.RIGHT -> if (onButtons) WheelAction.PRESS else WheelAction.COMPASS
        WheelKey.LONG_LEFT -> if (onButtons) WheelAction.BACK else WheelAction.LEAVE_APP
        WheelKey.LONG_RIGHT -> if (onButtons) WheelAction.PRESS else WheelAction.MY_POSITION
    }
}

/**
 * Tells a new press from a keyboard repeating "down" while a key is held. A press counts at once, on "down". A "down" without
 * the release of the one before (it went to a window that has just closed) still counts if it comes too early or too late for a repeat.
 */
class KeyPresses {
    private class Held(val since: Long, var last: Long)
    private val held = mutableMapOf<Int, Held>()

    /** True = a new press of [keyCode]. */
    fun down(keyCode: Int, nowMs: Long): Boolean {
        val h = held[keyCode]
        if (h != null && nowMs - h.since >= FIRST_REPEAT_MS && nowMs - h.last <= RemoteInput.AUTO_REPEAT_GAP_MS) { h.last = nowMs; return false }
        held[keyCode] = Held(nowMs, nowMs)
        return true
    }

    /** How long the key was held (ms), null = its press wasn't seen. */
    fun up(keyCode: Int, nowMs: Long): Long? = held.remove(keyCode)?.let { nowMs - it.since }

    private companion object {
        /** Android repeats a held key after 400 ms at the earliest. */
        const val FIRST_REPEAT_MS = 350L
    }
}
