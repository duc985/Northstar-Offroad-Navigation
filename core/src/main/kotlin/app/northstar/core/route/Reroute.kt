package app.northstar.core.route

import app.northstar.core.gpx.GpxRecording
import java.util.Locale

/**
 * When to compute the route again: the rider has been off the route ([app.northstar.core.nav.TrackMatch.offTrack])
 * for [offForMs] and the last computation is at least [minIntervalMs] ago (online routing costs credits). From the
 * second time in a row on the pause doubles, up to [maxIntervalMs]: whoever keeps riding another way wants to, or there
 * is no route. Once the rider has been on the route for [settledMs], it is short again.
 */
class RerouteGate(
    private val offForMs: Long = 6_000,
    private val minIntervalMs: Long = 20_000,
    private val maxIntervalMs: Long = 120_000,
    private val settledMs: Long = 30_000,
) {
    private var offSince: Long? = null
    private var onSince: Long? = null
    private var lastAt: Long? = null
    private var pauseMs = minIntervalMs
    private var inARow = 0

    /** The route is computed again from [nowMs] on, whatever comes of it. */
    fun again(nowMs: Long) {
        if (++inARow > 1) pauseMs = (pauseMs * 2).coerceAtMost(maxOf(minIntervalMs, maxIntervalMs))
        routed(nowMs)
    }

    /** A new route is there since [nowMs]. */
    fun routed(nowMs: Long) { lastAt = nowMs; offSince = null }

    /** One navigation result; true = compute the route again now. */
    fun update(offRoute: Boolean, nowMs: Long): Boolean {
        if (!offRoute) {
            offSince = null
            val since = onSince ?: nowMs.also { onSince = it }
            if (nowMs - since >= settledMs) { pauseMs = minIntervalMs; inARow = 0 }
            return false
        }
        onSince = null
        val since = offSince ?: nowMs.also { offSince = it }
        if (nowMs - since < offForMs) return false
        val last = lastAt
        return last == null || nowMs - last >= pauseMs
    }
}

/** A route as GPX text – it goes into the track list and is followed like any track. */
object RouteGpx {
    fun write(route: Route, name: String): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"Northstar\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        append("<metadata><name>").append(GpxRecording.escape(name)).append("</name></metadata>\n")
        append("<trk><name>").append(GpxRecording.escape(name)).append("</name><trkseg>\n")
        for (p in route.points) {
            append("<trkpt lat=\"").append(fmt(p.lat)).append("\" lon=\"").append(fmt(p.lon)).append('"')
            val e = p.ele
            if (e != null) append("><ele>").append(String.format(Locale.US, "%.1f", e)).append("</ele></trkpt>\n")
            else append("/>\n")
        }
        append("</trkseg></trk>\n</gpx>\n")
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.6f", v)
}
