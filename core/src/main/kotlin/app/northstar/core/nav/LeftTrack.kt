package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import kotlin.math.abs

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
    /** At the last position: on the track, at [alongM]. */
    var onTrack = false
        private set
    /** Right on it: a road leading away at an angle isn't for long. */
    var isClose = false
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
        onTrack = near.distanceM <= ON_TRACK_M
        isClose = near.distanceM <= CLOSE_M
        if (onTrack) { alongM = near.alongM; riddenM = 0.0 }
    }

    /** Back to where the rider turned off. */
    fun turnOff(here: GeoPoint): JoinPoint = point(alongM).let { JoinPoint(it.lat, it.lon, alongM, distanceMeters(here, it)) }

    /**
     * The point of the whole track nearest to [here], ridden already or not; null where that is the turn-off itself, or
     * hardly away from it. The part still to come wins where it is about as near: nobody wants to ride a stretch again for
     * nothing, and a way there and back on the same road has two such points.
     */
    fun nearest(here: GeoPoint): JoinPoint? {
        val ahead = if (reversed) TrackJoin.nearest(track, here.lat, here.lon, toM = alongM) else TrackJoin.nearest(track, here.lat, here.lon, fromM = alongM)
        val any = TrackJoin.nearest(track, here.lat, here.lon) ?: return null
        val p = ahead?.takeIf { it.distanceM <= any.distanceM + AS_NEAR_M } ?: any
        return p.takeIf { abs(skippedM(it)) >= WORTH_M }
    }

    /** So much of the track is left out when it is joined at [p]; negative: so much is ridden again. */
    fun skippedM(p: JoinPoint): Double = if (reversed) alongM - p.alongM else p.alongM - alongM

    private fun point(m: Double) = track.poseAt(m).let { GeoPoint(it.lat, it.lon) }

    companion object {
        /** The nearest point is what the rider expects first, unless a quick tap would cost them a large part of the track. */
        fun nearestFirst(skippedM: Double): Boolean = abs(skippedM) <= MUCH_M

        /** The [route] back to the track passes [turnOff] on its way to another place. */
        fun leadsVia(route: List<TrackPoint>, turnOff: JoinPoint): Boolean =
            TrackJoin.nearest(Track("", route), turnOff.lat, turnOff.lon)?.let { it.distanceM <= ON_TRACK_M } == true

        private const val MUCH_M = 10_000.0
        /** On the track: a little more than snapping allows, a road beside it is mostly further away. */
        private const val ON_TRACK_M = 30.0
        private const val CLOSE_M = 15.0
        private const val MAX_ACCURACY_M = 50.0
        /** GPS noise and corners cut between two fixes. */
        private const val SLACK_M = 60.0
        private const val WORTH_M = 100.0
        private const val AS_NEAR_M = 50.0
    }
}
