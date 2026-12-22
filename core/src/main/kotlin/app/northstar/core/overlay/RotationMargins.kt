package app.northstar.core.overlay

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** How far (left/right, top/bottom, in pixels) a map view of [width] × [height] turned by [degrees] reaches beyond the unturned one. */
fun rotationMargins(width: Float, height: Float, degrees: Float): Pair<Float, Float> {
    if (degrees == 0f || !degrees.isFinite()) return 0f to 0f
    val c = abs(cos(degrees * PI / 180)); val s = abs(sin(degrees * PI / 180))
    return ((width * c + height * s - width) / 2).toFloat().coerceAtLeast(0f) to ((width * s + height * c - height) / 2).toFloat().coerceAtLeast(0f)
}
