package app.northstar.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/** Position formats for the emergency card: decimal degrees, degrees/minutes/seconds and Plus Code (offline). */
object Coordinates {
    fun decimal(lat: Double, lon: Double): String = String.format(Locale.US, "%.5f, %.5f", lat, lon)

    /** 47°21'56.1"N  8°31'30.0"E */
    fun dms(lat: Double, lon: Double): String = "${dms(lat, 'N', 'S')}  ${dms(lon, 'E', 'W')}"

    private fun dms(v: Double, pos: Char, neg: Char): String {
        val tenths = Math.round(abs(v) * 36000.0) // tenths of a second, rounded once (no 60.0")
        val d = tenths / 36000; val m = tenths % 36000 / 600; val s = tenths % 600
        return String.format(Locale.US, "%d°%02d'%02d.%d\"%c", d, m, s / 10, s % 10, if (v < 0) neg else pos)
    }

    private const val ALPHABET = "23456789CFGHJMPQRVWX"

    /** Open Location Code (Plus Code) with 10 digits, about 14 × 14 m, e.g. "8FVC9G8F+6X". */
    fun plusCode(lat: Double, lon: Double): String {
        val la = floor((lat.coerceIn(-90.0, 90.0) + 90.0) * 8000.0).toLong().coerceAtMost(180L * 8000 - 1)
        var lo = floor((lon + 180.0) * 8000.0).toLong() % (360L * 8000)
        if (lo < 0) lo += 360L * 8000
        val sb = StringBuilder()
        var div = 160_000L // 20^4
        repeat(5) {
            sb.append(ALPHABET[((la / div) % 20).toInt()]).append(ALPHABET[((lo / div) % 20).toInt()])
            if (sb.length == 8) sb.append('+')
            div /= 20
        }
        return sb.toString()
    }
}
