package app.northstar.core

import java.util.Locale
import kotlin.math.roundToInt

/**
 * How distances, speeds, heights and temperatures are shown: km, km/h, m or miles, mph, ft; °C or °F. Everything inside
 * Northstar stays metric – only the text on the screen is converted, always through here.
 */
data class UnitFormat(val miles: Boolean = false, val fahrenheit: Boolean = false) {
    val distanceUnit: String get() = if (miles) "mi" else "km"
    val speedUnit: String get() = if (miles) "mph" else "km/h"
    val heightUnit: String get() = if (miles) "ft" else "m"

    /** Meters of one [distanceUnit]. */
    val distanceUnitM: Double get() = if (miles) MILE_M else 1000.0

    /** Kilometers (as the trip meters and the fuel estimate count them) in [distanceUnit]. */
    fun fromKm(km: Double): Double = km * 1000 / distanceUnitM

    /** "123.4 km" / "76.7 mi" with fixed decimals. */
    fun distance(m: Double, decimals: Int): String = number(m / distanceUnitM, decimals) + " " + distanceUnit

    /** The number of [longDistance] without its unit. */
    fun longDistanceNumber(m: Double): String = (m / distanceUnitM).let { number(it, if (it < 10) 1 else 0) }

    /** One decimal below 10, else whole: "9.9 km", "12 km" / "6.2 mi", "12 mi". */
    fun longDistance(m: Double): String = longDistanceNumber(m) + " " + distanceUnit

    /** Below this [shortDistance] is in meters or feet: 1000 m, 1000 ft. */
    val shortLimitM: Double get() = if (miles) 1000 * FOOT_M else 1000.0

    /** Near things in steps of 10 m or 10 ft, farther ones as [longDistance]: "350 m", "2.4 km" / "350 ft", "1.5 mi". */
    fun shortDistance(m: Double): String =
        if (m < shortLimitM) "${((if (miles) m / FOOT_M else m) / 10).roundToInt() * 10} $heightUnit" else longDistance(m)

    /** Speed as a whole number in [speedUnit]. */
    fun speed(mps: Double): Int = (mps * 3600 / distanceUnitM).roundToInt()

    /** Height, climb or GPS accuracy as a whole number in [heightUnit]. */
    fun height(m: Double): Int = (if (miles) m / FOOT_M else m).roundToInt()

    fun heightText(m: Double): String = "${height(m)} $heightUnit"

    /** "87 °C" / "189 °F" */
    fun temperature(celsius: Int): String = if (fahrenheit) "${(celsius * 9 / 5.0 + 32).roundToInt()} °F" else "$celsius °C"

    private fun number(v: Double, decimals: Int) = String.format(Locale.US, "%.${decimals}f", v)

    companion object {
        const val MILE_M = 1609.344
        const val FOOT_M = 0.3048

        /** Countries with miles on their road signs. */
        private val MILE_COUNTRIES = setOf("US", "GB", "LR", "MM")

        /**
         * Miles or kilometers for a device: its measurement system when the user chose one ([system], the locale's
         * Unicode type "ms": metric, ussystem, uksystem), else by [country].
         */
        fun usesMiles(system: String?, country: String): Boolean = when (system) {
            "metric" -> false
            "ussystem", "uksystem" -> true
            else -> country.uppercase(Locale.ROOT) in MILE_COUNTRIES
        }
    }
}

/** The units in use, set by the app from its settings; the screen is built anew after a change. */
object Units {
    @Volatile var current = UnitFormat()
}

/** Shorthand for [Units.current]. */
val units: UnitFormat get() = Units.current
