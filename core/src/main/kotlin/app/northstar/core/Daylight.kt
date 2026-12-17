package app.northstar.core

/**
 * Daylight at a position: [sunsetMs] today's sunset (null in polar day/night), [leftMs] daylight left until then
 * (null when it is dark), [nextSunriseMs] the next sunrise while it is dark (null in polar night/day).
 */
data class Daylight(val sunsetMs: Long?, val leftMs: Long?, val dark: Boolean, val nextSunriseMs: Long?)

/** Sunset and remaining daylight, calculated offline ([sunTimes]) for the local solar day at [lon]. */
fun daylight(lat: Double, lon: Double, nowMs: Long): Daylight {
    val shift = (lon * 240_000).toLong() // solar day instead of UTC day – correct far east/west too
    val today = sunTimes(lat, lon, nowMs + shift)
    if (today.polarDay) return Daylight(null, null, dark = false, nextSunriseMs = null)
    if (today.polarNight) return Daylight(null, null, dark = true, nextSunriseMs = null)
    val rise = today.sunriseMs!!; val set = today.sunsetMs!!
    return when {
        nowMs < rise -> Daylight(set, null, dark = true, nextSunriseMs = rise)
        nowMs <= set -> Daylight(set, set - nowMs, dark = false, nextSunriseMs = null)
        else -> Daylight(set, null, dark = true, nextSunriseMs = sunTimes(lat, lon, nowMs + shift + DAY_MS).sunriseMs)
    }
}

private const val DAY_MS = 86_400_000L
