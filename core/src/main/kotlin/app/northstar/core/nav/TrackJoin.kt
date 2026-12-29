package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track

/** A point of a track to ride to: where it is, how far along the track it lies and how far away it is from here. */
data class JoinPoint(val lat: Double, val lon: Double, val alongM: Double, val distanceM: Double)

/** Where to join a track: its start (in the riding direction) or the point nearest to the rider ("start from here"). */
object TrackJoin {
    /** First point in the riding direction – the last one of the file when the track is ridden in reverse. */
    fun start(track: Track, reversed: Boolean, lat: Double?, lon: Double?): JoinPoint? {
        if (track.points.isEmpty()) return null
        val p = if (reversed) track.points.last() else track.points.first()
        val along = if (reversed) track.lengthMeters else 0.0
        val d = if (lat != null && lon != null) distanceMeters(GeoPoint(lat, lon), GeoPoint(p.lat, p.lon)) else Double.NaN
        return JoinPoint(p.lat, p.lon, along, d)
    }

    /**
     * The track's point nearest to ([lat], [lon]) – projected onto the segments, so long straight segments work too.
     * Only between [fromM] and [toM] along the track. Null for an empty track.
     */
    fun nearest(track: Track, lat: Double, lon: Double, fromM: Double = 0.0, toM: Double = Double.MAX_VALUE): JoinPoint? {
        val pts = track.points
        if (pts.isEmpty()) return null
        val cum = track.cumulativeMeters
        // Local flat projection around the rider (metres) – exact enough for "nearest"
        val kx = 111_320.0 * kotlin.math.cos(Math.toRadians(lat)); val ky = 110_540.0
        var best: JoinPoint? = null
        var bestD2 = Double.MAX_VALUE
        for (i in 0 until pts.size - 1) {
            if (cum[i + 1] < fromM) continue
            if (cum[i] > toM) break
            val ax = (pts[i].lon - lon) * kx; val ay = (pts[i].lat - lat) * ky
            val bx = (pts[i + 1].lon - lon) * kx; val by = (pts[i + 1].lat - lat) * ky
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val seg = cum[i + 1] - cum[i]
            val lo = if (seg > 0) ((fromM - cum[i]) / seg).coerceIn(0.0, 1.0) else 0.0
            val hi = if (seg > 0) ((toM - cum[i]) / seg).coerceIn(lo, 1.0) else 1.0
            val t = (if (len2 > 0) -(ax * dx + ay * dy) / len2 else 0.0).coerceIn(lo, hi)
            val px = ax + t * dx; val py = ay + t * dy
            val d2 = px * px + py * py
            if (d2 < bestD2) {
                bestD2 = d2
                val pLat = pts[i].lat + (pts[i + 1].lat - pts[i].lat) * t
                val pLon = pts[i].lon + (pts[i + 1].lon - pts[i].lon) * t
                best = JoinPoint(pLat, pLon, cum[i] + seg * t, 0.0)
            }
        }
        return best?.let { it.copy(distanceM = distanceMeters(GeoPoint(lat, lon), GeoPoint(it.lat, it.lon))) }
    }
}
