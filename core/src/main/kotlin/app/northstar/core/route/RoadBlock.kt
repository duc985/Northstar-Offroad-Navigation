package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.poseAt
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/**
 * "Road blocked": the way ahead of the rider is closed. The stretch is a chain of circles that no route may touch
 * ([RouteAvoid.blocked] are their centers).
 */
object RoadBlock {
    /** Wide enough for a GPX line beside its road, narrow enough for the next road. */
    const val RADIUS_M = 20.0
    /** The rider stands in front of the barrier, often at the junction before it: the stretch begins a little further on. */
    private const val FIRST_M = 50.0
    private const val STEP_M = 30.0
    /** A circle around the rider would close every way out. */
    private const val CLEAR_M = RADIUS_M + 10
    /** Behind the closed stretch, where a track is joined again. */
    private const val REJOIN_M = 60.0

    /**
     * Centers for the next [stretchM] of [track] from [alongM] on (against its direction if [reversed]). Empty = the track ends
     * there, or the rider is all around it.
     */
    fun ahead(track: Track, alongM: Double, reversed: Boolean, stretchM: Double, here: GeoPoint, /** Beside the end of a route. */ destination: GeoPoint? = null): List<GeoPoint> {
        val left = if (reversed) alongM else track.lengthMeters - alongM
        val end = (if (reversed) track.points.first() else track.points.last()).toGeoPoint()
        return generateSequence(FIRST_M) { it + STEP_M }.takeWhile { it <= FIRST_M + stretchM && it < left }
            .map { m -> track.poseAt(if (reversed) alongM - m else alongM + m).let { GeoPoint(it.lat, it.lon) } }
            .filter { distanceMeters(it, here) >= CLEAR_M && distanceMeters(it, end) >= CLEAR_M && (destination == null || distanceMeters(it, destination) >= CLEAR_M) }.toList()
    }

    /** Where along [track] the rider is behind the closed stretch; null = it reaches to the end. */
    fun rejoinM(track: Track, alongM: Double, reversed: Boolean, stretchM: Double): Double? {
        val ahead = FIRST_M + stretchM + REJOIN_M
        return (if (reversed) alongM - ahead else alongM + ahead).takeIf { it > 0 && it < track.lengthMeters }
    }

    /** The router found no way round: [points] still lead through the closed stretch. */
    fun isOn(points: List<TrackPoint>, blocked: List<GeoPoint>): Boolean = blocked.any { b -> (1 until points.size).any { distance(b, points[it - 1], points[it]) < RADIUS_M - 5 } }

    /** Tells when the rider goes through the closed stretch: seen at two places of it, not only at the barrier or on a crossing road. */
    class Ridden(val blocked: List<GeoPoint>) {
        private val seen = LinkedHashSet<GeoPoint>()
        var through = false
            private set

        fun update(here: GeoPoint) {
            if (through) return
            val near = blocked.filter { distanceMeters(it, here) < RADIUS_M }
            seen += near
            // Not one place each of two different roads
            through = near.any { n -> seen.any { distanceMeters(it, n) in THROUGH_M..2 * THROUGH_M } }
        }
    }

    /** For the router: without the circles around a rider who rolled up to the barrier, else there would be no way out. The rest stays closed. */
    fun clearOf(blocked: List<GeoPoint>, here: GeoPoint): List<GeoPoint> = blocked.filter { distanceMeters(it, here) >= CLEAR_M }

    /**
     * What is still closed after a restart, when nobody knows how the rider came to [here] ([Ridden]): with the closed stretch
     * before and behind them they rode into it, and the road is open after all.
     */
    fun afterRestart(blocked: List<GeoPoint>, here: GeoPoint): List<GeoPoint> {
        val at = blocked.indices.filter { distanceMeters(blocked[it], here) < RADIUS_M }
        fun near(i: Int, n: Int) = blocked.getOrNull(n)?.let { distanceMeters(it, blocked[i]) in THROUGH_M..2 * THROUGH_M } == true
        return if (at.any { near(it, it - 2) && near(it, it + 2) }) emptyList() else blocked
    }

    /** As text for the settings and back; what can't be read is left out. */
    fun write(blocked: List<GeoPoint>): String = blocked.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lat, it.lon) }

    fun read(text: String?): List<GeoPoint> = text.orEmpty().split(';').take(MAX_POINTS).mapNotNull { p ->
        val lat = p.substringBefore(',').toDoubleOrNull(); val lon = p.substringAfter(',', "").toDoubleOrNull()
        if (lat != null && lon != null && abs(lat) <= 90 && abs(lon) <= 180) GeoPoint(lat, lon) else null
    }

    /** BRouter's parameter "nogos" (lon,lat,radius|…); null for none. */
    fun nogos(blocked: List<GeoPoint>): String? = blocked.takeIf { it.isNotEmpty() }?.joinToString("|") { String.format(Locale.US, "%.6f,%.6f,%.0f", it.lon, it.lat, RADIUS_M) }

    /** A little less than two steps. */
    private const val THROUGH_M = 50.0
    private const val MAX_POINTS = 500

    private fun distance(p: GeoPoint, a: TrackPoint, b: TrackPoint): Double {
        val m = 111_195.0; val k = m * cos(Math.toRadians(p.lat))
        val ax = (a.lon - p.lon) * k; val ay = (a.lat - p.lat) * m
        val dx = (b.lon - a.lon) * k; val dy = (b.lat - a.lat) * m
        val l = dx * dx + dy * dy
        val t = if (l > 0) (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0) else 0.0
        return hypot(ax + t * dx, ay + t * dy)
    }
}
