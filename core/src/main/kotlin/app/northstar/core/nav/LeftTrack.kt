package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track

/**
 * A track the rider leaves for a fuel station: knows where they turned off, and where they can go on afterwards.
 *
 * The way to the station often follows the track for a while. So the place moves along ([update]) as long as the rider is
 * on the track, and stays where they were on it last. A track met again elsewhere (a loop, a crossing) doesn't count:
 * nobody gets further along the track than they have ridden.
 */
class LeftTrack(val track: Track, val reversed: Boolean, alongM: Double) {
    /** Where the rider left it, along the track (in the direction of the file). */
    var alongM: Double = alongM.coerceIn(0.0, track.lengthMeters)
        private set
    private var last: GeoPoint? = null
    /** Ridden since the rider was last seen on the track. */
    private var riddenM = 0.0

    fun update(here: GeoPoint, speedMps: Double, accuracyM: Double?) {
        // Such a position may be anywhere
        if ((accuracyM ?: 0.0) > MAX_ACCURACY_M) return
        val before = last
        when {
            // Continued after a restart: at least the straight line was ridden
            before == null -> { riddenM = distanceMeters(point(alongM), here); last = here }
            // Standing, the position wanders: that is no way ridden
            speedMps >= Standstill.STANDING_MPS -> { riddenM += distanceMeters(before, here); last = here }
        }
        val reach = riddenM * 1.2 + SLACK_M
        val near = TrackJoin.nearest(track, here.lat, here.lon, alongM - reach, alongM + reach) ?: return
        if (near.distanceM <= ON_TRACK_M) { alongM = near.alongM; riddenM = 0.0 }
    }

    /** Back to where the rider turned off. */
    fun turnOff(here: GeoPoint): JoinPoint = point(alongM).let { JoinPoint(it.lat, it.lon, alongM, distanceMeters(here, it)) }

    /** The point nearest to [here] on the part still to come; null where that is the turn-off itself, or hardly further. */
    fun ahead(here: GeoPoint): JoinPoint? {
        val p = if (reversed) TrackJoin.nearest(track, here.lat, here.lon, toM = alongM) else TrackJoin.nearest(track, here.lat, here.lon, fromM = alongM)
        return p?.takeIf { skippedM(it) >= WORTH_M }
    }

    /** So much of the track is left out when it is joined at [p]. */
    fun skippedM(p: JoinPoint): Double = kotlin.math.abs(p.alongM - alongM)

    private fun point(m: Double) = track.poseAt(m).let { GeoPoint(it.lat, it.lon) }

    private companion object {
        /** On the track: a little more than snapping allows, a road beside it is mostly further away. */
        const val ON_TRACK_M = 30.0
        const val MAX_ACCURACY_M = 50.0
        /** GPS noise and corners cut between two fixes. */
        const val SLACK_M = 60.0
        const val WORTH_M = 300.0
    }
}
