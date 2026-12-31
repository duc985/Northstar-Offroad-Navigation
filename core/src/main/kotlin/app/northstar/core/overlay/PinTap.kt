package app.northstar.core.overlay

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The destination's pin under a finger. It stands upright on a turned map; all sizes in dp. */
object PinTap {
    const val HEAD_RADIUS = 14f
    const val HEAD_ABOVE_TIP = 36.4f
    /** Generous for gloves, but ends above the tip: what the pin points at can still be tapped. */
    private const val REACH = 28f

    /** Is the point [x], [y] (from the tip, y down, on the map before it is turned by [rotationDeg]) on the pin's head? */
    fun isOnHead(x: Float, y: Float, rotationDeg: Float): Boolean {
        val a = Math.toRadians(rotationDeg.toDouble())
        val sx = x * cos(a) - y * sin(a)
        val sy = x * sin(a) + y * cos(a)
        return hypot(sx, sy + HEAD_ABOVE_TIP) <= REACH
    }
}
