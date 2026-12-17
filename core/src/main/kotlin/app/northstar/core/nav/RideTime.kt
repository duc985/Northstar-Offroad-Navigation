package app.northstar.core.nav

/**
 * Rough riding time for a track from its surface: an average of [ROAD_KMH] on paved roads and [OFFROAD_KMH] on
 * gravel, unpaved and trails (breaks not included). Stretches the map knows nothing about count as road.
 */
object RideTime {
    const val ROAD_KMH = 50.0
    const val OFFROAD_KMH = 30.0

    /** Hours for [lengthKm]; [summaryKm] = km per surface class (null without a map: all road). */
    fun hours(lengthKm: Double, summaryKm: Map<SurfaceClass, Double>?): Double {
        val offroad = summaryKm.orEmpty()
            .filterKeys { it == SurfaceClass.GRAVEL || it == SurfaceClass.UNPAVED || it == SurfaceClass.TRAIL }
            .values.sum().coerceIn(0.0, lengthKm)
        return (lengthKm - offroad) / ROAD_KMH + offroad / OFFROAD_KMH
    }
}
