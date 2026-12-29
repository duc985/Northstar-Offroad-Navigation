package app.northstar.core.obd

/** Coolant too hot: from which temperature the dashboard warns – engines differ, so the rider chooses. */
object CoolantWarning {
    /** No warning. */
    const val OFF = 0
    const val DEFAULT_C = 105
    /** Warning temperatures to choose from (°C). */
    val CHOICES_C = listOf(OFF, 100, 105, 110, 115, 120)
    /** The warning ends this much below its temperature, so that it doesn't flicker. */
    private const val COOLED_BY_C = 3

    /** Whether to warn at [coolantC], [before] = warned until now. */
    fun isHot(coolantC: Int?, warnAtC: Int, before: Boolean): Boolean =
        coolantC != null && warnAtC > OFF && (coolantC >= warnAtC || before && coolantC > warnAtC - COOLED_BY_C)
}
