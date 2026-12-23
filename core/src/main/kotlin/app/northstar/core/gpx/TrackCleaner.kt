package app.northstar.core.gpx

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import java.time.Instant

/**
 * Takes GPS jumps out of a recorded ride: in a forest or a gorge single fixes (or a few in a row) lie 50–100 m beside
 * the way and come back. Such an excursion is recognized by speed – far more than the rider had around that moment –
 * and dropped as a whole. Everything else stays untouched: no smoothing, no moved points, hairpins and fast roads
 * included. A jump that doesn't come back (GPS found a new position) is kept.
 */
object TrackCleaner {
    /** A step shorter than this is never a jump. */
    private const val MIN_JUMP_M = 30.0
    /** Faster than this and than [SPEED_FACTOR] × the usual speed around it: a jump. */
    private const val MIN_JUMP_MPS = 12.0
    private const val SPEED_FACTOR = 3.0
    /** Speed "around it": the median over this many steps on each side. */
    private const val WINDOW = 7
    /** The track has to be back within this many points and seconds. */
    private const val MAX_RUN = 20
    private const val MAX_RUN_MS = 45_000L

    class Point(val position: GeoPoint, val timeMs: Long)

    /** Indices of the [points] (one segment, in time order) that stay. */
    fun keep(points: List<Point>): List<Int> {
        if (points.size < 3) return points.indices.toList()
        val usual = usualSpeeds(points)
        fun jump(a: Int, b: Int): Boolean {
            val d = distanceMeters(points[a].position, points[b].position)
            return d > MIN_JUMP_M && d / seconds(points[a], points[b]) > maxOf(MIN_JUMP_MPS, SPEED_FACTOR * usual[b])
        }
        val kept = ArrayList<Int>(points.size)
        kept += 0
        var i = 1
        while (i < points.size) {
            val last = kept.last()
            if (!jump(last, i)) { kept += i++; continue }
            // The very first point may be the wrong one: those after it agree with each other, not with it
            if (kept.size == 1 && i + 2 < points.size && !jump(i, i + 1) && !jump(i + 1, i + 2) && jump(last, i + 1)) {
                kept[0] = i++
                continue
            }
            var back = i + 1
            while (back < points.size && back - i <= MAX_RUN && points[back].timeMs - points[last].timeMs <= MAX_RUN_MS && jump(last, back)) back++
            val found = back < points.size && back - i <= MAX_RUN && points[back].timeMs - points[last].timeMs <= MAX_RUN_MS
            when {
                found -> { kept += back; i = back + 1 }
                points.size - i <= 2 -> i = points.size // the ride ends with a jump
                else -> kept += i++
            }
        }
        return kept
    }

    /** Median speed of the steps around each point. */
    private fun usualSpeeds(points: List<Point>): DoubleArray {
        val step = DoubleArray(points.size) { if (it == 0) 0.0 else distanceMeters(points[it - 1].position, points[it].position) / seconds(points[it - 1], points[it]) }
        return DoubleArray(points.size) { i ->
            val w = step.copyOfRange(maxOf(1, i - WINDOW), minOf(points.size, i + WINDOW + 1))
            w.sort()
            if (w.isEmpty()) 0.0 else w[w.size / 2]
        }
    }

    /** Recordings hold whole seconds: at least one. */
    private fun seconds(a: Point, b: Point) = ((b.timeMs - a.timeMs) / 1000.0).coerceAtLeast(1.0)

    /** A cleaned recording: the GPX text and how many points were taken out. */
    class Cleaned(val gpx: String, val removed: Int)

    private val POINT = Regex("""<trkpt lat="(-?[0-9.]+)" lon="(-?[0-9.]+)">.*<time>([^<]*)</time>""")

    /**
     * Cleaned copy of a recording written by [GpxRecording]; kept points stay exactly as they were recorded, segment
     * by segment, and so do the waypoints. Null if fewer than two points are left.
     */
    fun clean(lines: Sequence<String>, name: String): Cleaned? {
        val segments = mutableListOf(mutableListOf<Pair<Point, String>>())
        val waypoints = mutableListOf<String>()
        for (l in lines) {
            if (RecordedWaypoints.isWaypoint(l)) { waypoints += l; continue }
            if (l.startsWith("</trkseg><trkseg>")) { if (segments.last().isNotEmpty()) segments += mutableListOf<Pair<Point, String>>(); continue }
            val m = POINT.find(l) ?: continue
            val lat = m.groupValues[1].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: continue
            val lon = m.groupValues[2].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: continue
            val time = runCatching { Instant.parse(m.groupValues[3]).toEpochMilli() }.getOrNull() ?: continue
            segments.last() += Point(GeoPoint(lat, lon), time) to l
        }
        val all = segments.sumOf { it.size }
        val kept = segments.map { s -> keep(s.map { it.first }).map { s[it].second } }.filter { it.isNotEmpty() }
        val left = kept.sumOf { it.size }
        if (left < 2) return null
        val gpx = buildString {
            append(GpxRecording.header(name, waypoints))
            kept.forEachIndexed { i, s ->
                if (i > 0) append(GpxRecording.SEGMENT_BREAK)
                for (l in s) append(l).append('\n')
            }
            append(GpxRecording.FOOTER)
        }
        return Cleaned(gpx, all - left)
    }
}
