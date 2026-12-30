package app.northstar.core.remote

/**
 * The buttons of a handlebar remote like the DMD Remote 2: joystick, two round buttons, zoom rocker. From [NEXT] on:
 * functions without a key of their own, for other remotes (taught in the settings, [RemoteKeyMap]).
 */
enum class RemoteButton { UP, DOWN, LEFT, RIGHT, A, B, ZOOM_IN, ZOOM_OUT, NEXT, PREVIOUS, CENTER, TRACK_UP, WAYPOINT }

/** What a remote asks Northstar to do. */
sealed interface RemoteAction {
    data object ZoomIn : RemoteAction
    data object ZoomOut : RemoteAction
    /**
     * Move the view a step towards this screen direction (−1/0/+1 each; y down), repeated while held. [step] = this is a
     * new deflection out of the middle ([StickGate]): where the joystick moves a frame instead of the map, only that counts.
     */
    data class Pan(val dx: Int, val dy: Int, val step: Boolean = false) : RemoteAction
    /** Back to the own position, follow mode on. */
    data object Recenter : RemoteAction
    /** Track-up ↔ north-up. */
    data object ToggleNorthUp : RemoteAction
    /** The keys taught for "To my position" and "Track-up ↔ north-up": the map only, never the framed button or a dialog. */
    data object CenterKey : RemoteAction
    data object TrackUpKey : RemoteAction
    /** Menu mode on/off: the joystick moves a frame over the buttons instead of the map. */
    data class MenuMode(val on: Boolean) : RemoteAction
    /** Menu mode: move the frame (a joystick direction, or [RemoteButton.NEXT] / [RemoteButton.PREVIOUS]). */
    data class Focus(val button: RemoteButton) : RemoteAction
    /** Menu mode: press the framed button. */
    data object Select : RemoteAction
    /** Menu mode: one step back (close a page or dialog). */
    data object Back : RemoteAction
    /** Save the current position as a waypoint (B held, outside menu mode). */
    data object MarkWaypoint : RemoteAction
    /** The key taught for "Waypoint": always a waypoint, also when B held is used for something else. */
    data object WaypointKey : RemoteAction
    /** A movement of the BMW Wonder Wheel; what it does depends on what is on the screen ([WheelInput.action]). */
    data class Wheel(val key: WheelKey) : RemoteAction
}

/**
 * Key codes of the DMD Remote 2. Over Bluetooth it is a keyboard (Android key codes); over the DMD cable
 * DMD's service sends the same numbers in a broadcast. Numbers instead of android.view.KeyEvent – :core has no Android.
 */
object RemoteKeys {
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val ENTER = 66
    const val ESCAPE = 111
    const val NUMPAD_ENTER = 160
    const val F6 = 136
    const val F7 = 137

    // Other codes handlebar remotes are known to send (keyboard/gamepad profiles)
    const val PAGE_UP = 92
    const val PAGE_DOWN = 93
    const val BUTTON_A = 96
    const val BUTTON_B = 97
    const val ZOOM_IN_KEY = 168
    const val ZOOM_OUT_KEY = 169
    const val PLUS = 81
    const val MINUS = 69
    const val NUMPAD_ADD = 157
    const val NUMPAD_SUBTRACT = 156

    /** Every key with a function, the DMD Remote 2's own ones first. */
    val ALL: List<Int> = listOf(
        DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT, ENTER, ESCAPE, F6, F7,
        DPAD_CENTER, NUMPAD_ENTER, BUTTON_A, BUTTON_B, ZOOM_IN_KEY, ZOOM_OUT_KEY, PAGE_UP, PAGE_DOWN, PLUS, MINUS, NUMPAD_ADD, NUMPAD_SUBTRACT,
    )

    fun button(keyCode: Int): RemoteButton? = when (keyCode) {
        DPAD_UP -> RemoteButton.UP
        DPAD_DOWN -> RemoteButton.DOWN
        DPAD_LEFT -> RemoteButton.LEFT
        DPAD_RIGHT -> RemoteButton.RIGHT
        ENTER, DPAD_CENTER, NUMPAD_ENTER, BUTTON_A -> RemoteButton.A
        ESCAPE, BUTTON_B -> RemoteButton.B
        F6, ZOOM_IN_KEY, PAGE_UP, PLUS, NUMPAD_ADD -> RemoteButton.ZOOM_IN
        F7, ZOOM_OUT_KEY, PAGE_DOWN, MINUS, NUMPAD_SUBTRACT -> RemoteButton.ZOOM_OUT
        else -> null
    }
}

/**
 * A joystick that reports positions (gamepad hat or stick axes, −1..1) instead of arrow keys: turns them into
 * arrow key presses and releases (key code, down) for [RemoteKeys.button].
 */
class StickKeys {
    private var x = 0
    private var y = 0

    fun update(ax: Float, ay: Float): List<Pair<Int, Boolean>> {
        val nx = dir(ax, x); val ny = dir(ay, y)
        val out = mutableListOf<Pair<Int, Boolean>>()
        if (nx != x) {
            if (x != 0) out += (if (x < 0) RemoteKeys.DPAD_LEFT else RemoteKeys.DPAD_RIGHT) to false
            if (nx != 0) out += (if (nx < 0) RemoteKeys.DPAD_LEFT else RemoteKeys.DPAD_RIGHT) to true
            x = nx
        }
        if (ny != y) {
            if (y != 0) out += (if (y < 0) RemoteKeys.DPAD_UP else RemoteKeys.DPAD_DOWN) to false
            if (ny != 0) out += (if (ny < 0) RemoteKeys.DPAD_UP else RemoteKeys.DPAD_DOWN) to true
            y = ny
        }
        return out
    }

    /** Pushed from half way on, let go only near the middle: a stick trembling around one threshold isn't several pushes. */
    private fun dir(v: Float, now: Int) = when {
        v <= -0.5f || (now < 0 && v < -RELEASE) -> -1
        v >= 0.5f || (now > 0 && v > RELEASE) -> 1
        else -> 0
    }

    private companion object { const val RELEASE = 0.25f }
}

/**
 * Turns button presses and releases into [RemoteAction]s – long presses and key repeat included, as the
 * remote itself only reports down and up. Pure logic: the caller passes the time and calls [tick] about
 * every [TICK_MS] while a button is held.
 *
 * Map: rocker zooms (held: keeps zooming), joystick pans (held: keeps panning), A = back to the position,
 * B = track-up ↔ north-up, B held = waypoint at the position, A held = menu mode. Menu mode: joystick moves the frame (one
 * step per deflection, [StickGate]), A selects, B goes back, A held leaves menu mode. The rocker zooms in both.
 * Remotes without a joystick: NEXT/PREVIOUS move the frame button by button and start menu mode by themselves.
 */
class RemoteInput {
    var menuMode = false
        private set

    private class Held(val button: RemoteButton, val since: Long, var nextRepeat: Long, var longDone: Boolean = false) {
        /** Last "down" seen for it (keyboard auto repeat included). */
        var lastDown = since
    }

    private val held = mutableMapOf<RemoteButton, Held>()
    private var gate = StickGate()

    val anyHeld: Boolean get() = held.isNotEmpty()

    fun press(button: RemoteButton, nowMs: Long): List<RemoteAction> {
        val step = isStick(button) && gate.press(button, nowMs)
        held[button]?.let { h ->
            // Keyboards repeat "down" while held – our own repeat handles that
            if (nowMs - h.lastDown <= AUTO_REPEAT_GAP_MS) { h.lastDown = nowMs; return emptyList() }
            // A new press long after the last "down": its release never arrived (e.g. it went to a popup) – start over
            held.remove(button)
        }
        val h = Held(button, nowMs, nowMs + firstRepeatMs(button))
        held[button] = h
        return when (button) {
            RemoteButton.A, RemoteButton.B -> emptyList() // decided on release / when held long
            else -> listOfNotNull(stepAction(button, step))
        }
    }

    fun release(button: RemoteButton, nowMs: Long): List<RemoteAction> {
        gate.release(button, nowMs)
        val h = held.remove(button) ?: return emptyList()
        if (h.longDone) return emptyList()
        return when (button) {
            RemoteButton.A -> listOf(if (menuMode) RemoteAction.Select else RemoteAction.Recenter)
            RemoteButton.B -> listOf(if (menuMode) RemoteAction.Back else RemoteAction.ToggleNorthUp)
            else -> emptyList()
        }
    }

    /** Repeats and long presses of the held buttons. */
    fun tick(nowMs: Long): List<RemoteAction> {
        val out = mutableListOf<RemoteAction>()
        // Nobody holds a button that long: its release got lost – stop repeating it. A keyboard that still repeats
        // "down" really holds it (otherwise A held past the limit would come back as a new press and toggle menu mode)
        held.values.removeAll { nowMs - it.lastDown >= MAX_HOLD_MS }
        for (h in held.values) {
            when (h.button) {
                RemoteButton.A -> if (!h.longDone && nowMs - h.since >= LONG_PRESS_MS) {
                    h.longDone = true
                    menuMode = !menuMode
                    out += RemoteAction.MenuMode(menuMode)
                }
                // B held on the map: waypoint here (in menu mode B stays "back" on release)
                RemoteButton.B -> if (!h.longDone && !menuMode && nowMs - h.since >= LONG_PRESS_MS) {
                    h.longDone = true
                    out += RemoteAction.MarkWaypoint
                }
                RemoteButton.CENTER, RemoteButton.TRACK_UP, RemoteButton.WAYPOINT -> Unit // once per press
                else -> while (nowMs >= h.nextRepeat) {
                    stepAction(h.button, step = false)?.let { out += it }
                    h.nextRepeat += repeatMs(h.button)
                }
            }
        }
        return out
    }

    /** Leave menu mode from outside (e.g. the rider touched the screen). */
    fun leaveMenuMode(): List<RemoteAction> {
        if (!menuMode) return emptyList()
        menuMode = false
        return listOf(RemoteAction.MenuMode(false))
    }

    /** This remote is out of use from now on: what is held never gets its release. */
    fun letGo(): List<RemoteAction> {
        held.clear(); gate = StickGate()
        return leaveMenuMode()
    }

    private fun stepAction(b: RemoteButton, step: Boolean): RemoteAction? = when (b) {
        RemoteButton.NEXT, RemoteButton.PREVIOUS ->
            if (menuMode) RemoteAction.Focus(b) else { menuMode = true; RemoteAction.MenuMode(true) }
        RemoteButton.CENTER -> RemoteAction.CenterKey
        RemoteButton.TRACK_UP -> RemoteAction.TrackUpKey
        RemoteButton.WAYPOINT -> RemoteAction.WaypointKey
        RemoteButton.ZOOM_IN -> RemoteAction.ZoomIn
        RemoteButton.ZOOM_OUT -> RemoteAction.ZoomOut
        RemoteButton.UP, RemoteButton.DOWN, RemoteButton.LEFT, RemoteButton.RIGHT ->
            if (menuMode) RemoteAction.Focus(b).takeIf { step } else RemoteAction.Pan(dx(b), dy(b), step)
        else -> null
    }

    private fun isStick(b: RemoteButton) = b == RemoteButton.UP || b == RemoteButton.DOWN || b == RemoteButton.LEFT || b == RemoteButton.RIGHT

    private fun isZoom(b: RemoteButton) = b == RemoteButton.ZOOM_IN || b == RemoteButton.ZOOM_OUT

    private fun isStep(b: RemoteButton) = b == RemoteButton.NEXT || b == RemoteButton.PREVIOUS

    private fun firstRepeatMs(b: RemoteButton) = when {
        isZoom(b) -> ZOOM_FIRST_REPEAT_MS
        menuMode || isStep(b) -> FOCUS_FIRST_REPEAT_MS
        else -> PAN_REPEAT_MS
    }

    private fun repeatMs(b: RemoteButton) = when {
        isZoom(b) -> ZOOM_REPEAT_MS
        menuMode || isStep(b) -> FOCUS_REPEAT_MS
        else -> PAN_REPEAT_MS
    }

    private fun dx(b: RemoteButton) = when (b) { RemoteButton.LEFT -> -1; RemoteButton.RIGHT -> 1; else -> 0 }
    private fun dy(b: RemoteButton) = when (b) { RemoteButton.UP -> -1; RemoteButton.DOWN -> 1; else -> 0 }

    companion object {
        const val TICK_MS = 50L
        const val LONG_PRESS_MS = 800L
        const val ZOOM_FIRST_REPEAT_MS = 600L
        const val ZOOM_REPEAT_MS = 400L
        const val PAN_REPEAT_MS = 100L
        const val FOCUS_FIRST_REPEAT_MS = 500L
        const val FOCUS_REPEAT_MS = 250L
        /** Keyboard auto repeat sends "down" every ~50 ms (first after ~500 ms); a longer gap means a new press. */
        const val AUTO_REPEAT_GAP_MS = 1_000L
        /** A button "held" longer than this lost its release. */
        const val MAX_HOLD_MS = 10_000L
    }
}
