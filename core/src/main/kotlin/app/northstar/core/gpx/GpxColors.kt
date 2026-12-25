package app.northstar.core.gpx

/**
 * Track colors as GPX files name them (ACT, for example, marks its harder variants red): Garmin's `DisplayColor`, a
 * fixed list of names, and the hex color of the `gpx_style` extension. Result: opaque ARGB, or null for no usable color.
 */
object GpxColors {
    /** Garmin's names, in shades that can be told apart on the map. White and Transparent would not be seen. */
    private val GARMIN = mapOf(
        "black" to 0xFF212121, "darkred" to 0xFF8B0000, "darkgreen" to 0xFF1B5E20, "darkyellow" to 0xFFA68A00,
        "darkblue" to 0xFF0D2F9E, "darkmagenta" to 0xFF8E0A9A, "darkcyan" to 0xFF00697A, "lightgray" to 0xFF9E9E9E,
        "darkgray" to 0xFF616161, "red" to 0xFFD50000, "green" to 0xFF00C853,
        "yellow" to 0xFFFFEA00, // lemon: away from orange and the yellow of the map's roads (FFDF33)
        "blue" to 0xFF2962FF, "magenta" to 0xFFD500F9, "cyan" to 0xFF00B8D4,
    ).mapValues { it.value.toInt() }

    private val HEX = Regex("#?([0-9a-fA-F]{6})")
    /** All channels above this: nearly white, not seen on the track's white edge. */
    private const val TOO_LIGHT = 0xE0

    fun garmin(name: String): Int? = GARMIN[name.trim().lowercase()]

    fun hex(value: String): Int? {
        val rgb = HEX.matchEntire(value.trim())?.groupValues?.get(1)?.toInt(16) ?: return null
        if (minOf(rgb shr 16, rgb shr 8 and 0xFF, rgb and 0xFF) > TOO_LIGHT) return null
        return rgb or (0xFF shl 24)
    }
}
