package app.northstar.core.route

/**
 * How far offline routing usually gets before it runs out of time (straight line). Only a hint for the rider before the
 * start: BRouter has no fixed limit, and how far it gets depends on the device and the roads. Measured on a DMD Nor7:
 * Road gave up beyond about 550 km, Offroad a little beyond 300 km.
 */
object OfflineReach {
    fun meters(profile: RouteProfile): Double = when (profile) {
        RouteProfile.ROAD -> 500_000.0
        RouteProfile.OFFROAD_LIGHT, RouteProfile.OFFROAD, RouteProfile.OFFROAD_HARD -> 300_000.0
    }

    /** True = [distanceM] is probably too far for offline routing with [profile]. */
    fun probablyTooFar(distanceM: Double, profile: RouteProfile): Boolean = distanceM > meters(profile)
}
