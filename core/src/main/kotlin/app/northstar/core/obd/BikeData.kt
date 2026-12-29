package app.northstar.core.obd

/** Values of the bike from the WunderLINQ app; null = not sent, or not believable. */
data class BikeData(val rpm: Int? = null, val coolantC: Int? = null, val volts: Double? = null, val rangeKm: Double? = null) {
    /** Nothing from a bike: until one is connected the WunderLINQ app sends 0 rpm and nothing else. */
    val isEmpty: Boolean get() = (rpm ?: 0) == 0 && coolantC == null && volts == null && rangeKm == null

    companion object {
        /** Keys of the extras in the WunderLINQ app's broadcast (its MotorcycleData.getExtraKey). */
        const val RPM = "rpm"
        const val ENGINE_TEMP = "engineTemperature"
        const val VOLTAGE = "voltage"
        const val RANGE = "fuelRange"

        /** Any app can send such a broadcast: only numbers in a believable range count, whatever type they come in. */
        fun of(extra: (String) -> Any?): BikeData {
            fun number(key: String, range: ClosedFloatingPointRange<Double>): Double? =
                (extra(key) as? Number)?.toDouble()?.takeIf { it.isFinite() && it in range }
            return BikeData(
                rpm = number(RPM, 0.0..20_000.0)?.toInt(),
                coolantC = number(ENGINE_TEMP, -40.0..200.0)?.toInt(),
                volts = number(VOLTAGE, 1.0..20.0),
                rangeKm = number(RANGE, 0.0..1_500.0),
            )
        }
    }
}

/**
 * Decides whether the values are still true. The WunderLINQ app repeats its last ones every second, also when the bike is
 * long gone: so they only count while something comes, and a running engine's values never stand still for long, a stopped one's not for minutes.
 */
class BikeFeed {
    private var data = BikeData()
    private var receivedAt = 0L
    private var changedAt = 0L

    fun onData(new: BikeData, nowMs: Long) {
        if (new != data) changedAt = nowMs
        data = new
        receivedAt = nowMs
    }

    /** The WunderLINQ app lost the bike. What it repeats from now on is old until a value changes. */
    fun onDisconnected() { receivedAt = 0L; changedAt = 0L }

    /** The values to show now, null = none. */
    fun current(nowMs: Long): BikeData? {
        if (data.isEmpty || receivedAt == 0L || changedAt == 0L || nowMs - receivedAt > SILENT_MS) return null
        if (nowMs - changedAt > if ((data.rpm ?: 0) > 0) FROZEN_MS else STANDING_MS) return null
        return data
    }

    companion object {
        const val SILENT_MS = 5_000L
        const val FROZEN_MS = 15_000L
        /** Engine off: the values may stand still for a while, but not forever – the ignition may be off without a word. */
        const val STANDING_MS = 180_000L
    }
}
