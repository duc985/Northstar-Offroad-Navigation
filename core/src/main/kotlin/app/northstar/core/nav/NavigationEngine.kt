package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.angleDiff
import app.northstar.core.bearingDegrees
import app.northstar.core.destination
import app.northstar.core.normalizeDegrees
import app.northstar.core.gpx.Track
import app.northstar.core.gpx.Waypoint
import kotlin.math.abs

/** One GPS fix as delivered by the location source. */
data class GpsFix(
    val lat: Double,
    val lon: Double,
    val speedMps: Double?,
    val bearingDeg: Double?,
    val accuracyM: Double?,
    val timeMillis: Long,
    val simulated: Boolean = false,
    val altitudeM: Double? = null,
    /** Monotonic receive time (e.g. SystemClock.elapsedRealtime) – independent of GPS/device clock. */
    val receivedAtMs: Long = timeMillis,
    /** Vertical accuracy of [altitudeM] (m), where the device reports one. */
    val verticalAccuracyM: Double? = null,
) {
    /**
     * The fix with impossible values removed – everything that enters Northstar goes through here (GPS, ride logs):
     * a speed, bearing, accuracy or altitude that is not finite (or a negative speed/accuracy) becomes unknown;
     * a position that is not finite or outside ±90°/±180° makes the whole fix unusable (null). Mock-location apps
     * and faulty GNSS drivers do deliver such values.
     */
    fun sanitized(): GpsFix? {
        if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val s = speedMps?.takeIf { it.isFinite() && it >= 0.0 }
        val b = bearingDeg?.takeIf { it.isFinite() }?.let(::normalizeDegrees)
        val a = accuracyM?.takeIf { it.isFinite() && it >= 0.0 }
        val alt = altitudeM?.takeIf { it.isFinite() }
        val va = verticalAccuracyM?.takeIf { it.isFinite() && it >= 0.0 }
        return if (s == speedMps && b == bearingDeg && a == accuracyM && alt == altitudeM && va == verticalAccuracyM) this
        else copy(speedMps = s, bearingDeg = b, accuracyM = a, altitudeM = alt, verticalAccuracyM = va)
    }
}

/** The direction the rider rides in, for a router; null while standing or walking the bike: then the GPS gives any. */
val GpsFix.courseDeg: Double? get() = bearingDeg?.takeIf { (speedMps ?: 0.0) >= 2.0 }

/** Where and how to draw the own position. */
data class DisplayPose(val lat: Double, val lon: Double, val headingDeg: Double?)

/** Next curve with the distance to its start. */
data class CurveAhead(val curve: Curve, val distanceM: Double)

/** A fuel station from the offline map. */
data class FuelStation(val lat: Double, val lon: Double, val name: String?)

/** Everything the UI needs after one fix. */
data class NavState(
    val fix: GpsFix,
    val speedMps: Double,
    /** Position/heading to show now: snapped to the track while riding on it, else raw GPS. */
    val display: DisplayPose,
    /** Expected display pose when the next fix is due (for smooth animation without lag). */
    val predicted: DisplayPose,
    val snapped: Boolean,
    val autoZoom: Int,
    val match: TrackMatch?,
    val nextCurve: CurveAhead?,
    val nextWaypoint: WaypointAhead?,
    val wrongDirection: Boolean,
    val reversed: Boolean,
    /** The next curve or roundabout of the track and the one after it (on a route of its own the turns count: `RouteGuidance.hints`). */
    val hints: Hints? = null,
    /** All roundabouts on the track in travel direction (from the offline map). */
    val roundabouts: List<RoundaboutPass> = emptyList(),
    /** Next fuel station within reach of the track ahead (distance along the track + detour). */
    val nextFuel: Ahead<FuelStation>? = null,
    /** The map was searched for stations along the followed track: without [nextFuel] there is none ahead (else: not known yet). */
    val fuelKnown: Boolean = false,
    /** Next gate/barrier/ford on the track ahead. */
    val nextObstacle: Ahead<Obstacle>? = null,
    /** Surface at the current position (from the offline map), null if unknown/not computed. */
    val surface: SurfaceClass? = null,
    /** Remaining climb/descent to the end of the track (needs elevation data). */
    val climb: ClimbAhead? = null,
    /** Less than [NavigationEngine.END_M] left on the active track. */
    val nearEnd: Boolean = false,
    /** Time between fixes the receiver delivers (s): 1.0 for most phones, 0.1–0.2 for 5–10 Hz receivers. */
    val fixIntervalS: Double = 1.0,
    /** Height above sea level to show and record: the fix's, unless implausible (see [AltitudeFilter]). */
    val altitudeM: Double? = null,
    /** The followed track was ridden to its end (see [TrackFinish]); stays set until another track is followed. */
    val finished: FinishedTrack? = null,
    /** Next roundabout on the track ahead (from the offline map). */
    val nextRoundabout: RoundaboutAhead? = null,
    /** The track all of this was measured on; null = none was followed. */
    val track: Track? = null,
) {
    /**
     * What this says about [track] in the direction [reversed]. Right after another track was chosen the newest state still
     * belongs to the one before: its distances mean nothing on the new one and are left out until the next fix.
     */
    fun on(track: Track?, reversed: Boolean): NavState =
        if (isSameWay(track, this.track) && (track == null || reversed == this.reversed)) this
        else copy(
            match = null, nextCurve = null, nextWaypoint = null, wrongDirection = false, reversed = reversed, hints = null, roundabouts = emptyList(), nextFuel = null,
            fuelKnown = false, nextObstacle = null, surface = null, climb = null, nearEnd = false, finished = null, nextRoundabout = null, track = track,
        )
}

/** The list of tracks is read again after every change of a file: the same track is another object then. */
private fun isSameWay(a: Track?, b: Track?): Boolean = a === b ||
    a != null && b != null && a.points.size == b.points.size && a.lengthMeters == b.lengthMeters &&
    a.points.firstOrNull() == b.points.firstOrNull() && a.points.lastOrNull() == b.points.lastOrNull()

/**
 * Everything that depends on the followed track and its direction. Building it is the expensive part
 * (matcher grid, curves sampled every 10 m, waypoint projection) – done in the background with
 * [NavigationEngine.prepareTrack], then swapped in with [NavigationEngine.setTrack] in no time.
 */
class TrackSetup internal constructor(
    val track: Track?,
    val reversed: Boolean,
    internal val matcher: TrackMatcher?,
    internal val curves: CurveDetector?,
    internal val waypointIndex: WaypointIndex?,
    /** Followed again from here (along the track) after a break, e.g. at a fuel station. */
    internal val resumeAtM: Double? = null,
)

/** Map-derived data of a track (direction independent), prepared in the background. */
class TrackExtras internal constructor(
    val track: Track,
    internal val fuelIndex: AlongTrackIndex<FuelStation>?,
    internal val surface: TrackSurface?,
    internal val elevation: ElevationProfile?,
    /** The curves without the bends of the roundabouts, forward and reversed; null if there are none on the way. */
    internal val curves: Pair<CurveDetector, CurveDetector>?,
)

/**
 * Navigation logic independent of Android: heading smoothing, auto-zoom, track matching,
 * snapping, curve guidance, next waypoint and wrong-direction detection.
 *
 * Works with any fix rate – detected from the fixes themselves: the position is computed and predicted for
 * every fix (5–10 Hz receivers: a smoother, more exact arrow), while the decisions that count fixes
 * (off-track, wrong direction) only take one fix about every second, so they behave the same at any rate.
 */
class NavigationEngine {

    private val headingFilter = HeadingFilter()
    private var autoZoom = AutoZoom()
    private var altitudes = AltitudeFilter()

    private var track: Track? = null
    private var reversed = false
    private var matcher: TrackMatcher? = null
    private var curves: CurveDetector? = null
    private var roundCurves: Pair<CurveDetector, CurveDetector>? = null
    private var waypointIndex: WaypointIndex? = null
    private var fuelIndex: AlongTrackIndex<FuelStation>? = null
    private var surface: TrackSurface? = null
    private var elevation: ElevationProfile? = null
    private var lastFixTime: Long? = null
    /** Raw GPS courses of the last ~2 s while moving (receive time ms, course) – for the turn rate. */
    private val courses = ArrayDeque<Pair<Long, Double>>()
    /** Recent times between fixes (s) – the receiver's fix rate. */
    private val intervals = ArrayDeque<Double>()
    /** Receive time of the last fix that counted for the decisions (≈ one per second). */
    private var lastDecisionAt: Long? = null

    /** Position and heading shown while standing. */
    private val standstill = Standstill()
    private val finish = TrackFinish()

    // Wrong direction: progress along the track (in travel direction) over recent on-track fixes
    private val progress = ArrayDeque<Double>()
    private var wrongDirection = false

    /** Sets the track to follow (null = none). Convenience for tests; the app prepares in the background. */
    fun setTrack(track: Track?, reversed: Boolean, waypoints: List<Waypoint>) = setTrack(prepareTrack(track, reversed, waypoints))

    /**
     * Swaps in a prepared track. Map data ([TrackExtras]) is kept when only the direction changed –
     * it doesn't depend on the direction.
     */
    fun setTrack(setup: TrackSetup) {
        if (setup.track === track && setup.reversed == reversed) return
        // Its file was changed (renamed, a POI edited): the ride goes on where it is, on the track or off it, not where it was joined before
        val before = matcher?.takeIf { it.alongM != null && setup.track != null && setup.reversed == reversed && isSameWay(setup.track, track) }
        if (setup.track !== track) { fuelIndex = null; surface = null; elevation = null; roundCurves = null }
        track = setup.track
        reversed = setup.reversed
        matcher = setup.matcher
        curves = setup.curves
        waypointIndex = setup.waypointIndex
        if (before != null) { matcher?.continueFrom(before); return }
        progress.clear(); wrongDirection = false
        // Another track or direction: the map turns to it, standing too. The end of following leaves the map as it is
        if (track != null) standstill.reset()
        finish.reset()
        setup.resumeAtM?.let { m -> track?.let { finish.resumeAt(if (reversed) it.lengthMeters - m else m) } }
    }

    /**
     * Forgets everything learnt from earlier fixes (heading, zoom, position on the track, direction), keeping the
     * track and its data – as if the app had just started. For a replayed ride, which jumps to another place and time.
     */
    fun reset() {
        headingFilter.reset()
        autoZoom = AutoZoom()
        altitudes = AltitudeFilter()
        matcher?.reset()
        lastFixTime = null
        courses.clear()
        intervals.clear()
        lastDecisionAt = null
        standstill.reset()
        finish.reset()
        progress.clear(); wrongDirection = false
    }

    /** Data computed in the background (convenience for tests). */
    fun setTrackData(forTrack: Track, fuel: List<FuelStation>?, surface: TrackSurface?, elevation: ElevationProfile?) =
        setTrackData(prepareExtras(forTrack, fuel, surface, elevation))

    /** Swaps in prepared map data; ignored if another track is followed by now. */
    fun setTrackData(extras: TrackExtras) {
        if (extras.track !== track) return
        extras.fuelIndex?.let { fuelIndex = it }
        extras.surface?.let { surface = it; roundCurves = extras.curves }
        extras.elevation?.let { elevation = it }
    }

    /**
     * The navigation result for the next fix. Impossible speed/bearing/accuracy values are ignored here as well
     * ([GpsFix.sanitized]); sources drop fixes with an unusable position before (this throws for them).
     */
    fun update(input: GpsFix): NavState {
        val fix = requireNotNull(input.sanitized()) { "unusable position" }
        val now = fix.receivedAtMs
        val dt = lastFixTime?.let { (now - it) / 1000.0 }?.takeIf { it > 0 } ?: 1.0
        lastFixTime = now
        val interval = fixInterval(dt)
        // Decisions that count fixes take about one per second – every fix at 1 Hz, every 5th/10th at 5/10 Hz
        val decide = lastDecisionAt.let { it == null || now - it >= decisionSpacingMs(interval) }
        if (decide) lastDecisionAt = now
        val speed = fix.speedMps ?: 0.0
        val gpsHeading = headingFilter.update(fix.bearingDeg, fix.speedMps, dt)
        // Raw GPS course – only while moving (below that it is noise) and right after the previous fix
        val course = fix.bearingDeg?.takeIf { speed >= COURSE_MIN_MPS && dt <= 2.0 }
        val zoom = autoZoom.update(speed * 3.6, now)
        val altitude = altitudes.update(fix)
        // The pose is predicted to when the next fix is due: the camera reaches it just then
        val horizon = interval

        val t = track; val m = matcher
        val match = if (t != null && m != null) m.update(fix.lat, fix.lon, gpsHeading, fix.speedMps, dt, fix.accuracyM, decide) else null

        // Snap to the track while clearly riding on it: no GPS jitter, no heading lag in curves
        val snapped = t != null && match != null && !match.offTrack && match.distanceToTrackM < SNAP_M &&
            (fix.accuracyM ?: 0.0) < 30.0 && !wrongDirection
        val dir = if (reversed) -1.0 else 1.0
        var display: DisplayPose
        var predicted: DisplayPose
        if (snapped) {
            display = trackPose(t, match.alongM, dir, fallbackHeading = gpsHeading)
            predicted = trackPose(t, match.alongM + dir * speed * horizon, dir, fallbackHeading = gpsHeading)
        } else {
            display = DisplayPose(fix.lat, fix.lon, gpsHeading)
            predicted = when {
                // The smoothed heading turns the map calmly but lags in curves (roundabout: up to ~70°) – a position
                // predicted along it drifts out of the curve. Use the raw course and its turn rate instead: an arc.
                course != null && speed > 0.5 -> {
                    val turn = turnRate(now, course)
                    val w = Math.toRadians(abs(turn) * horizon)
                    val len = speed * horizon
                    val chord = if (w < 1e-6) len else len * 2 * kotlin.math.sin(w / 2) / w
                    destination(GeoPoint(fix.lat, fix.lon), course + turn * horizon / 2, chord).let { DisplayPose(it.lat, it.lon, gpsHeading) }
                }
                gpsHeading != null && speed > 0.5 ->
                    destination(GeoPoint(fix.lat, fix.lon), gpsHeading, speed * horizon).let { DisplayPose(it.lat, it.lon, gpsHeading) }
                else -> display
            }
        }
        if (course == null) courses.clear() else {
            courses.addLast(now to course)
            while (courses.size > 1 && now - courses.first().first > TURN_SPAN_MAX_MS) courses.removeFirst()
        }

        // Standing: GPS wanders a few metres per fix, and the track's direction with it – the shown pose stays
        standstill.hold(display, speed, fix.accuracyM, now)?.let { display = it; predicted = it }

        // Wrong direction: clearly moving backwards along the track for ~100 m (one entry per second)
        if (match == null || match.offTrack) {
            progress.clear()
            if (match == null) wrongDirection = false
        } else if (decide && speed > 3.0) {
            progress.addLast(match.doneM)
            while (progress.size > 12) progress.removeFirst()
            if (progress.size >= 6) {
                val p = progress.last() - progress.first()
                if (p < -80.0) wrongDirection = true
                if (p > 30.0) wrongDirection = false
            }
        }

        val onTrack = match != null && !match.offTrack && !wrongDirection
        val rounds = surface?.roundabouts(reversed)
        val nextRoundabout = if (onTrack) rounds?.nextAhead(match.doneM) else null
        val curves = roundCurves?.let { if (reversed) it.second else it.first } ?: curves
        val nextCurve = if (onTrack) curves?.nextCurve(match.doneM)?.let { CurveAhead(it, (it.startM - match.doneM).coerceAtLeast(0.0)) } else null
        val passes = rounds?.passes.orEmpty()
        val hints = if (onTrack) Hints.onTrack(match.doneM, nextCurve, nextRoundabout, curves?.curves.orEmpty(), passes) else null
        val nextWaypoint = if (match != null) waypointIndex?.nextAhead(match.alongM, reversed) else null
        val nextFuel = if (match != null) fuelIndex?.nextAhead(match.alongM, reversed, minAheadM = 0.0) else null
        val nextObstacle = if (onTrack) surface?.obstacles?.nextAhead(match.alongM, reversed, minAheadM = 0.0)?.takeIf { it.distanceM <= OBSTACLE_RANGE_M } else null
        val surfaceNow = if (match != null && !match.offTrack) surface?.surfaceAt(match.alongM) else null
        val climb = if (match != null) elevation?.climbAhead(match.alongM, reversed) else null
        val nearEnd = match != null && !match.offTrack && !wrongDirection && match.remainingM < END_M

        val finished = t != null && match != null && finish.update(t, reversed, match, GeoPoint(fix.lat, fix.lon), speed, now)

        return NavState(
            fix = fix, speedMps = speed, display = display, predicted = predicted, snapped = snapped,
            autoZoom = zoom, match = match, nextCurve = nextCurve, hints = hints, roundabouts = if (match != null) passes else emptyList(), nextWaypoint = nextWaypoint,
            wrongDirection = wrongDirection, reversed = reversed,
            nextFuel = nextFuel, fuelKnown = match != null && fuelIndex != null, nextObstacle = nextObstacle, surface = surfaceNow, climb = climb, nearEnd = nearEnd,
            fixIntervalS = interval, altitudeM = altitude, finished = if (finished) FinishedTrack(t, reversed) else null, nextRoundabout = nextRoundabout,
            track = t,
        )
    }

    /**
     * The receiver's time between fixes: median of the last [INTERVALS] gaps (pauses and replay jumps over
     * 2 s left out), 1 s until known. Clamped to 0.05–1 s – longer gaps are lost fixes, not a slow receiver.
     */
    private fun fixInterval(dt: Double): Double {
        if (lastDecisionAt != null && dt <= 2.0) {
            intervals.addLast(dt)
            while (intervals.size > INTERVALS) intervals.removeFirst()
        }
        if (intervals.isEmpty()) return 1.0
        return intervals.sorted()[intervals.size / 2].coerceIn(0.05, 1.0)
    }

    /** At 1 Hz every fix decides; faster receivers: the first fix at least ~1 s after the last deciding one. */
    private fun decisionSpacingMs(interval: Double): Long =
        if (interval >= 0.7) 0L else (1000.0 - interval * 500.0).toLong()

    /**
     * Turn rate (°/s) of the raw course: against the course at least [TURN_SPAN_MIN_MS] earlier – the previous
     * fix at 1 Hz, about half a second back at 5–10 Hz (a single 0.1 s step is too noisy). 0 if none.
     */
    private fun turnRate(now: Long, course: Double): Double {
        val ref = courses.lastOrNull { now - it.first >= TURN_SPAN_MIN_MS } ?: return 0.0
        val span = (now - ref.first) / 1000.0
        if (span > 2.0) return 0.0
        return (angleDiff(ref.second, course) / span).coerceIn(-MAX_TURN_DEG_S, MAX_TURN_DEG_S)
    }

    /** Pose on the track at [alongM]; heading looks a little ahead so curves rotate the map smoothly. */
    private fun trackPose(track: Track, alongM: Double, dir: Double, fallbackHeading: Double?): DisplayPose {
        val p = track.poseAt(alongM)
        val a = track.poseAt(alongM - dir * 10.0); val b = track.poseAt(alongM + dir * 25.0)
        val heading = if (a.lat == b.lat && a.lon == b.lon) fallbackHeading
        else bearingDegrees(GeoPoint(a.lat, a.lon), GeoPoint(b.lat, b.lon))
        return DisplayPose(p.lat, p.lon, heading)
    }

    companion object {
        /** Builds the track-dependent helpers (expensive for long tracks – call off the main thread). */
        fun prepareTrack(track: Track?, reversed: Boolean, waypoints: List<Waypoint>, resumeAtM: Double? = null): TrackSetup = TrackSetup(
            track, reversed, resumeAtM = resumeAtM,
            matcher = track?.let { TrackMatcher(it, reversed).apply { if (resumeAtM != null) resumeAt(resumeAtM) } },
            curves = track?.let { CurveDetector(it, reversed) },
            waypointIndex = track?.let { WaypointIndex(it, waypoints) },
        )

        /** Projects the fuel stations onto the track (expensive – call off the main thread). */
        fun prepareExtras(track: Track, fuel: List<FuelStation>?, surface: TrackSurface?, elevation: ElevationProfile?) = TrackExtras(
            track,
            fuelIndex = fuel?.let { AlongTrackIndex(track, it, FUEL_OFFSET_M, { f -> f.lat }, { f -> f.lon }) },
            surface = surface, elevation = elevation,
            curves = surface?.takeIf { it.roundabouts(false).passes.isNotEmpty() || it.roundabouts(true).passes.isNotEmpty() }?.let {
                CurveDetector(track, false, it.roundabouts(false).bends) to CurveDetector(track, true, it.roundabouts(true).bends)
            },
        )

        private const val SNAP_M = 20.0
        /** Below this speed the GPS course is noise (as in [HeadingFilter]). */
        private const val COURSE_MIN_MPS = 2.0
        /** Highest turn rate used for the predicted position (tight hairpin at walking pace). */
        private const val MAX_TURN_DEG_S = 60.0
        /** The turn rate compares courses at least this far apart … */
        private const val TURN_SPAN_MIN_MS = 400L
        /** … and at most this far (older courses are dropped). */
        private const val TURN_SPAN_MAX_MS = 2_000L
        /** Gaps the fix rate is taken from. */
        private const val INTERVALS = 9
        /** Fuel stations up to this far from the track count as "along the track". */
        const val FUEL_OFFSET_M = 5_000.0
        /** Obstacles are announced (visually) within this distance. */
        const val OBSTACLE_RANGE_M = 2_000.0
        const val END_M = 300.0
    }
}

/** Interpolates between two poses (t in 0..1), heading along the shortest arc. */
fun interpolate(a: DisplayPose, b: DisplayPose, t: Double): DisplayPose {
    val h = when {
        a.headingDeg == null -> b.headingDeg
        b.headingDeg == null -> a.headingDeg
        else -> (a.headingDeg + angleDiff(a.headingDeg, b.headingDeg) * t + 360.0) % 360.0
    }
    return DisplayPose(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t, h)
}

/** True if the two poses differ noticeably (used to skip redundant redraws). */
fun DisplayPose.differs(o: DisplayPose): Boolean =
    abs(lat - o.lat) > 1e-7 || abs(lon - o.lon) > 1e-7 ||
        (headingDeg != null && o.headingDeg != null && abs(angleDiff(headingDeg, o.headingDeg)) > 0.2)
