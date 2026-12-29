package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters

/**
 * Keeps the map still while the rider stands. GPS wanders a few metres per fix: the shown position stays until a fix is
 * clearly further away than its own noise, and the heading stays altogether – taken from the followed track it would
 * swing with every metre the position wanders along a bend.
 *
 * Riding again: at once from [RIDING_MPS] (the GPS course is usable from there), at walking pace after [WALKING_MS] –
 * a single noisy speed is no start. Being pushed or crawling below [STANDING_MPS] turns the map after [MOVED_M].
 */
internal class Standstill {
    private var held: DisplayPose? = null
    /** Where the kept heading was taken. */
    private var headingAt: GeoPoint? = null
    private var walkingSince: Long? = null

    fun reset() { held = null; headingAt = null; walkingSince = null }

    /** The pose to show instead of [pose] while standing, null while riding. */
    fun hold(pose: DisplayPose, speedMps: Double, accuracyM: Double?, nowMs: Long): DisplayPose? {
        val h = held
        if (speedMps < STANDING_MPS) walkingSince = null
        else {
            var since = walkingSince
            if (since == null || nowMs < since) { since = nowMs; walkingSince = nowMs }
            if (h == null || speedMps >= RIDING_MPS || nowMs - since >= WALKING_MS) { reset(); return null }
        }
        val here = GeoPoint(pose.lat, pose.lon)
        val at = headingAt
        if (h == null || at == null) { headingAt = here; held = pose; return pose }
        val noise = accuracyM ?: 0.0
        val moved = distanceMeters(GeoPoint(h.lat, h.lon), here) >= maxOf(HOLD_M, noise)
        val turned = h.headingDeg == null || distanceMeters(at, here) >= maxOf(MOVED_M, 3 * noise)
        if (turned) headingAt = here
        return DisplayPose(
            if (moved) pose.lat else h.lat, if (moved) pose.lon else h.lon,
            if (turned) pose.headingDeg ?: h.headingDeg else h.headingDeg,
        ).also { held = it }
    }

    companion object {
        /** Below this speed (≈ 3.6 km/h) the rider is standing. */
        const val STANDING_MPS = 1.0
        const val RIDING_MPS = 2.0
        const val WALKING_MS = 2_000L
        /** Position changes smaller than this (or the GPS accuracy) are noise – two fixes ±4 m apart differ by up to 8 m. */
        const val HOLD_M = 8.0
        /** This far (or three times the accuracy) from where the heading was taken it is no noise any more. */
        const val MOVED_M = 25.0
    }
}
