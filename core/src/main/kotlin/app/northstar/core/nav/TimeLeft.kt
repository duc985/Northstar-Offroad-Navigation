package app.northstar.core.nav

import kotlin.math.roundToLong

/** Riding time still to come: "35 min", "2 h 05", from 10 h on in whole hours ("14 h") – it is an estimate. */
fun timeLeftText(seconds: Double): String {
    if (!seconds.isFinite() || seconds < 0) return "–"
    val min = (seconds / 60).roundToLong()
    return when {
        min < 1 -> "< 1 min"
        min < 60 -> "$min min"
        min < 600 -> "${min / 60} h %02d".format(java.util.Locale.US, min % 60)
        else -> "${(min + 30) / 60} h"
    }
}
