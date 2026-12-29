package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track

/** A track ridden to its end, in the direction it was followed. */
class FinishedTrack(val track: Track, val reversed: Boolean)

/**
 * Tells when the followed track is done: ridden, and its last point passed. Then following ends by itself.
 *
 * "Ridden" keeps a track from ending where it hasn't begun: on a loop or an out-and-back way the end lies at the start.
 * There half of the length must have been ridden, on other tracks [MIN_RIDDEN_M] – the rider may join them anywhere.
 */
internal class TrackFinish {
    private var riddenM = 0.0
    private var last: Pair<Double, Long>? = null
    /** Was within [NEAR_M] of the end, after riding the track. */
    private var reached = false
    private var standingSince: Long? = null
    private var done = false

    fun reset() { riddenM = 0.0; last = null; reached = false; standingSince = null; done = false }

    /** Followed again after a break at [doneM]: what lies before it is ridden. */
    fun resumeAt(doneM: Double) { reset(); riddenM = doneM }

    /** True from the moment the track is done until [reset]. */
    fun update(track: Track, reversed: Boolean, match: TrackMatch, here: GeoPoint, speedMps: Double, nowMs: Long): Boolean {
        if (done) return true
        val onTrack = !match.offTrack && match.distanceToTrackM < NEAR_M
        val before = last
        last = if (onTrack) match.doneM to nowMs else null
        if (onTrack && before != null) {
            val step = match.doneM - before.first
            val dt = ((nowMs - before.second) / 1000.0).coerceIn(0.0, MAX_GAP_S)
            // Jumps of the match to another part of the track are not ridden
            if (speedMps >= Standstill.STANDING_MPS && step > 0 && step <= speedMps * dt * 2 + JUMP_M) riddenM += step
        }
        val length = track.lengthMeters
        val a = track.points.first(); val b = track.points.last()
        val closed = distanceMeters(GeoPoint(a.lat, a.lon), GeoPoint(b.lat, b.lon)) < CLOSED_M
        val needed = if (closed) length / 2 else minOf(MIN_RIDDEN_M, length / 2)
        if (onTrack && match.remainingM < NEAR_M && riddenM >= needed) reached = true
        if (!reached) return false

        standingSince = if (speedMps < Standstill.STANDING_MPS && match.remainingM < NEAR_M) standingSince ?: nowMs else null
        val end = if (reversed) a else b
        done = match.remainingM < PASSED_M ||
            distanceMeters(here, GeoPoint(end.lat, end.lon)) > LEFT_M ||
            standingSince.let { it != null && nowMs - it >= PARKED_MS }
        return done
    }

    private companion object {
        const val MIN_RIDDEN_M = 100.0
        /** Start and end this close: the way ends where it began. */
        const val CLOSED_M = 200.0
        const val NEAR_M = 30.0
        /** Less than this left: the last point is passed (the match stays there from then on). */
        const val PASSED_M = 3.0
        /** Near the end and then this far away from it: turned off just before the last point. */
        const val LEFT_M = 60.0
        /** Parked just before the last point. */
        const val PARKED_MS = 10_000L
        const val JUMP_M = 10.0
        const val MAX_GAP_S = 5.0
    }
}
