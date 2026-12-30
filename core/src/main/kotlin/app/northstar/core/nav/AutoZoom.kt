package app.northstar.core.nav

/**
 * Zoom level by speed. Off-road: rather close in, junctions must be recognizable. Below 30 km/h the map is as close as
 * while standing, below 55 km/h one level wider, below 75 km/h another one.
 *
 * Calm on the road (ride 2026-12-18: 118 changes in 52 minutes, a quarter of them back within 20 s): each level is left
 * for a wider one only [hysteresisKmh] above its limit and after [zoomOutAfterMs] (a short burst does not count), and
 * zooming in waits [zoomInAfterMs] of the lower speed – a short touch of the brakes keeps the overview. That was 5 s, too late
 * on the bike. Two recorded rides with 2 s instead of 5 s (2026-12-28 and 12-30): 22 changes instead of 21, 43 instead of
 * 39, and 4 instead of 4, 5 instead of 4 times in and out again within 20 s. 3 s was not calmer than 2 s.
 */
class AutoZoom(
    private val hysteresisKmh: Double = 5.0,
    private val zoomInAfterMs: Long = 2_000,
    private val zoomOutAfterMs: Long = 2_000,
) {

    private data class Band(val belowKmh: Double, val zoom: Int)

    private val bands = listOf(
        Band(30.0, 17),
        Band(55.0, 16),
        Band(75.0, 15),
        Band(Double.MAX_VALUE, 14),
    )

    var zoom: Int = bands.first().zoom
        private set

    /** Since when the speed has asked for another zoom, and whether in (closer) or out. */
    private var pendingSince: Long? = null
    private var pendingIn = false

    /** [nowMs]: monotonic time of the fix (receive time). */
    fun update(speedKmh: Double, nowMs: Long): Int {
        if (!speedKmh.isFinite()) return zoom // no band fits – keep the zoom (fixes are cleaned before, see GpsFix.sanitized)
        val closer = bands.first { speedKmh < it.belowKmh }.zoom
        val wider = bands.first { speedKmh < it.belowKmh + hysteresisKmh }.zoom
        // Between a limit and its hysteresis both fit: the level stays
        val target = if (closer > zoom) closer else if (wider < zoom) wider else zoom
        if (target == zoom) {
            pendingSince = null
            return zoom
        }
        val zoomIn = target > zoom
        var since = pendingSince
        if (since == null || zoomIn != pendingIn || nowMs < since) { since = nowMs; pendingSince = nowMs; pendingIn = zoomIn }
        if (nowMs - since >= if (zoomIn) zoomInAfterMs else zoomOutAfterMs) {
            zoom = target
            pendingSince = null
        }
        return zoom
    }
}
