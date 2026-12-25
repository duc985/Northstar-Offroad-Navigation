package app.northstar.core.gpx

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.nav.ElevationProfile
import java.time.Instant

/**
 * Figures of a finished ride recording, read from its file ([GpxRecording]). Times, speeds and heights are null if the
 * file doesn't give them (e.g. a recording with nothing but a waypoint).
 */
class RecordingStats(
    /** Distance within the segments – nothing is counted across a pause. */
    val lengthM: Double,
    /** Times of the first and the last point. */
    val startMs: Long?,
    val endMs: Long?,
    /** Time on the move; the rest between start and end are breaks ([breakMs]). */
    val movingMs: Long,
    val topSpeedMps: Double?,
    val upM: Double?,
    val downM: Double?,
    val maxM: Double?,
    /** Elevation along the ride for a small chart, at most [PROFILE_VALUES] values. */
    val profile: List<Double>,
    val waypoints: Int,
) {
    val totalMs: Long get() = if (startMs != null && endMs != null) (endMs - startMs).coerceAtLeast(0) else 0
    /** Stops, pauses and interruptions. */
    val breakMs: Long get() = (totalMs - movingMs).coerceAtLeast(0)
    /** Average while moving. */
    val averageSpeedMps: Double? get() = if (movingMs > 0) lengthM / (movingMs / 1000.0) else null

    private class Point(val position: GeoPoint, val eleM: Double?, val timeMs: Long)

    companion object {
        const val PROFILE_VALUES = 60
        /**
         * Slower than this from one point to the next: a stop. Standing still records no points ([RecordingFilter]), so
         * a break is one long step over a few meters.
         */
        private const val MIN_MOVING_MPS = 0.5
        /** The top speed is held at least this long: over a single second the GPS noise would count as speed. */
        private const val TOP_SPEED_MS = 5_000L

        private val POINT = Regex("""<trkpt lat="(-?[0-9.]+)" lon="(-?[0-9.]+)">(?:<ele>(-?[0-9.]+)</ele>)?<time>([^<]*)</time>""")

        /** Reads the [lines] of a recording; damaged ones are skipped. */
        fun read(lines: Sequence<String>): RecordingStats {
            val segments = mutableListOf(mutableListOf<Point>())
            var waypoints = 0
            for (l in lines) {
                if (RecordedWaypoints.isWaypoint(l)) { waypoints++; continue }
                if (l.startsWith("</trkseg><trkseg>")) { segments += mutableListOf<Point>(); continue }
                point(l)?.let { segments.last() += it }
            }
            return of(segments.filter { it.isNotEmpty() }, waypoints)
        }

        private fun point(line: String): Point? {
            val (lat, lon, ele, time) = POINT.find(line)?.destructured ?: return null
            return Point(
                GeoPoint(lat.toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null, lon.toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null),
                ele.toDoubleOrNull(), runCatching { Instant.parse(time).toEpochMilli() }.getOrNull() ?: return null,
            )
        }

        private fun of(segments: List<List<Point>>, waypoints: Int): RecordingStats {
            var length = 0.0; var moving = 0L
            for (s in segments) for (i in 1 until s.size) {
                val d = distanceMeters(s[i - 1].position, s[i].position)
                val ms = s[i].timeMs - s[i - 1].timeMs
                length += d
                if (ms > 0 && d / (ms / 1000.0) >= MIN_MOVING_MPS) moving += ms
            }
            // Segment by segment: the height changed while paused is not climbed on this ride
            val profiles = segments.filter { it.size >= 2 }.mapNotNull { s -> ElevationProfile.fromGpx(Track("", s.map { TrackPoint(it.position.lat, it.position.lon, it.eleM) })) }
            val heights = profiles.flatMap { it.elevations.asList() }
            val times = segments.flatten().map { it.timeMs }
            return RecordingStats(
                length, times.firstOrNull(), times.lastOrNull(), moving, segments.mapNotNull(::topSpeed).maxOrNull(),
                profiles.takeIf { it.isNotEmpty() }?.sumOf { it.totalUpM }, profiles.takeIf { it.isNotEmpty() }?.sumOf { it.totalDownM }, profiles.maxOfOrNull { it.maxM },
                thin(heights), waypoints,
            )
        }

        /** Fastest stretch of at least [TOP_SPEED_MS], GPS jumps left out; null if the segment is shorter. */
        private fun topSpeed(segment: List<Point>): Double? {
            val points = TrackCleaner.keep(segment.map { TrackCleaner.Point(it.position, it.timeMs) }).map { segment[it] }
            var top: Double? = null
            var from = 0; var meters = 0.0
            for (to in 1 until points.size) {
                meters += distanceMeters(points[to - 1].position, points[to].position)
                // The shortest stretch ending here that is long enough
                while (from + 1 < to && points[to].timeMs - points[from + 1].timeMs >= TOP_SPEED_MS) {
                    meters -= distanceMeters(points[from].position, points[from + 1].position); from++
                }
                val ms = points[to].timeMs - points[from].timeMs
                if (ms >= TOP_SPEED_MS) top = maxOf(top ?: 0.0, meters / (ms / 1000.0))
            }
            return top
        }

        private fun thin(values: List<Double>): List<Double> =
            if (values.size <= PROFILE_VALUES) values else List(PROFILE_VALUES) { values[(it.toLong() * (values.size - 1) / (PROFILE_VALUES - 1)).toInt()] }
    }
}
