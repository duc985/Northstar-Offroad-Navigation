package app.northstar.screen

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import app.northstar.core.angleDiff
import app.northstar.core.nav.DisplayPose
import app.northstar.core.nav.NavState
import app.northstar.core.nav.PoseAnimation
import app.northstar.core.nav.StartZoom
import app.northstar.core.nav.differs
import app.northstar.location.CompassHeading
import app.northstar.core.gpx.BoundingBox
import app.northstar.core.nav.MapReturn
import app.northstar.location.LocationHub
import app.northstar.map.NorthstarMap
import app.northstar.settings.Settings
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/** Auto-zoom resumes this long after a manual zoom (like DMD2). */
private const val RESUME_AFTER_MS = 10_000L
/** The map is redrawn at most this often while moving (~30 fps is enough). */
private const val FRAME_NS = 30_000_000L
/** Auto-zoom: largest offset of the rider's own zoom steps, and the map's zoom range. */
private const val MAX_ZOOM_OFFSET = 3
private const val MIN_ZOOM = 5
private const val MAX_ZOOM = 20
/** Surroundings of a place shown on the map, in degrees (~450 m). */
private const val PLACE_DEG = 0.004
/** Height of "Back to my position" with its distance to the lower edge (MapOverlays). */
private const val BACK_BUTTON_DP = 72

/** Hardware zoom keys (volume up/down): +1 / -1. Filled by the activity. */
internal val zoomKeys = MutableSharedFlow<Int>(extraBufferCapacity = 8)

/**
 * How the map follows the rider: follow mode, track-up/north-up, auto-zoom pause, current rotation.
 * Panning pauses follow mode; it resumes by itself when the map is left alone ([resumeAfterMs]).
 */
@Stable
internal class MapCamera(context: Context, private val map: NorthstarMap, private val settings: Settings) {
    private val startZoom = StartZoom(remembered = !map.hasMaps || settings.lastPosition() != null)
    private var following by mutableStateOf(true)
    var follow: Boolean
        get() = following
        set(on) {
            following = on
            if (on && viewing) { viewing = false; zoomOffset = offsetBefore; map.setZoom(zoomBefore) }
        }
    /** The map shows something the rider asked for ([showArea]): it stays there, see [MapReturn]. */
    var viewing by mutableStateOf(false)
        private set
    /** Zoom (and auto-zoom offset) from before [viewing]: back at the position the map looks as it did. */
    private var zoomBefore = 0
    private var offsetBefore = 0
    /** Track-up or north-up: kept in the settings, so it survives a restart and a map reload. */
    var trackUp by settings::trackUp
    /** Last time the rider moved, zoomed or turned the map (elapsed realtime). */
    var lastTouch = 0L
    /** The map goes back to the position this long after that (setting "Crosshair off after"); 0 = only by the button. */
    var resumeAfterMs = 10_000L
    /** The menu or a dialog is open: the countdown starts again once it is closed. */
    var menuOpen by mutableStateOf(false)
    var dialogOpen = false
    /** Auto-zoom is paused until then after a manual zoom (0 = not paused). */
    var zoomPausedUntil = 0L
    /** Current map rotation, read only in the draw phase (no recomposition): off-track arrow, north needle. */
    val rotation = mutableFloatStateOf(0f)
    /** Smooth movement between fixes. */
    val animation = PoseAnimation()
    /** Pose currently shown. */
    val shown: DisplayPose? get() = animation.shown
    val compass = CompassHeading(context)

    /**
     * Auto-zoom: the rider's own zoom steps on top of the speed zoom (−3…+3). So after a manual zoom the speed zoom
     * goes on from the chosen level instead of jumping back to its fixed levels.
     */
    var zoomOffset = 0

    /** Zoom level the camera knows of; another one on the map while following = the rider's double tap. */
    var knownZoom = 0

    fun manualZoom(d: Int) {
        if (!viewing) startZoom.chosen() // else the level is only for looking at the area
        val step = d.coerceIn(-1, 1)
        zoomedByRider(step)
        map.zoomBy(step, follow)
        knownZoom = map.zoomLevel
    }

    /** Auto-zoom pauses and goes on from the rider's level later. */
    private fun zoomedByRider(steps: Int) {
        zoomPausedUntil = SystemClock.elapsedRealtime() + RESUME_AFTER_MS
        lastTouch = SystemClock.elapsedRealtime()
        zoomOffset = (zoomOffset + steps).coerceIn(-MAX_ZOOM_OFFSET, MAX_ZOOM_OFFSET)
    }

    /** Called before a frame while following: a double tap zoomed the map past the camera – it counts like the zoom buttons. */
    fun noticeDoubleTap() {
        if (map.zoomLevel != knownZoom) { zoomedByRider(map.zoomLevel - knownZoom); knownZoom = map.zoomLevel }
    }

    /** Called before a frame while following: the first one ever leaves the overview ([StartZoom]). */
    fun leaveOverview() {
        startZoom.following(map.targetZoom, settings.autoZoom)?.let(map::setZoom)
    }

    /** Keeps the place and the zoom level for the next start. While [viewing] the level is the one to go back to. */
    fun rememberPosition() {
        val zoom = if (viewing) zoomBefore else map.targetZoom
        if (map.hasMaps && startZoom.remember(zoom)) map.center.let { settings.saveLastPosition(it.latitude, it.longitude, zoom) }
    }

    /** Back to following the position, auto-zoom on again. Already following: the position goes back to its place. */
    fun resumeFollow() {
        if (follow) map.recenter()
        follow = true; zoomPausedUntil = 0
    }

    /** The map is moved with the remote: pause following like a touch would. */
    fun panned() { follow = false; lastTouch = SystemClock.elapsedRealtime() }

    /** "Show on the map": the whole area above the button "Back to my position", north up. It stays until the rider wants to go back. */
    fun showArea(b: BoundingBox) = show(b, BACK_BUTTON_DP)

    /** The same for a single place with its surroundings; the place is right under the crosshair. */
    fun showPlace(lat: Double, lon: Double) = show(BoundingBox(lat - PLACE_DEG, lon - PLACE_DEG, lat + PLACE_DEG, lon + PLACE_DEG), 0)

    private fun show(b: BoundingBox, bottomDp: Int) {
        if (!viewing) { zoomBefore = map.targetZoom; offsetBefore = zoomOffset }
        panned()
        viewing = true
        map.resetRotation()
        map.zoomTo(b.minLat, b.minLon, b.maxLat, b.maxLon, bottomDp)
    }

    fun northUp() { map.resetRotation(); rotation.floatValue = 0f }

    /**
     * Dock button: track-up ↔ north-up; if the map was turned by hand, north goes back up first.
     * Returns true if track-up was switched on but can't turn the map yet (no course, no compass).
     */
    fun toggleTrackUp(compassWhenStanding: Boolean): Boolean {
        lastTouch = SystemClock.elapsedRealtime()
        if (!trackUp && abs(angleDiff(map.currentRotation.toDouble(), 0.0)) > 1.0) { northUp(); return false }
        trackUp = !trackUp
        if (!trackUp) { northUp(); return false }
        return shown?.headingDeg == null && !(compassWhenStanding && compass.available)
    }

    /** Called every second: map untouched for a while → crosshair off, back to the position ([MapReturn]). */
    fun autoResume(s: NavState?, gpsOk: Boolean, elapsed: Long) {
        if (menuOpen || dialogOpen) { lastTouch = elapsed; return }
        if (!MapReturn.counts(viewing, s?.speedMps ?: 0.0)) { lastTouch = elapsed; return }
        if (!follow && s != null && gpsOk && MapReturn.isDue(viewing, resumeAfterMs, elapsed - lastTouch)) follow = true
    }
}

/**
 * What was last handed to the map (pose + camera mode), and the map's own zoom level and height with it – to skip redundant
 * redraws. The last two change without the camera (double tap, dashboard on/off) and move the position away from its place.
 */
internal data class AppliedCamera(val pose: DisplayPose, val follow: Boolean, val trackUp: Boolean, val zoom: Int?, val mapZoom: Int, val mapHeight: Int) {
    /** Tiny differences of the pose don't count. */
    fun needsRedraw(last: AppliedCamera?) = last == null || pose.differs(last.pose) || copy(pose = last.pose) != last
}

/** Touch, zoom keys, start position, compass and the smooth movement of the map with each fix. */
@SuppressLint("ClickableViewAccessibility")
@Composable
internal fun MapCameraEffects(camera: MapCamera, map: NorthstarMap, settings: Settings) {
    // Panning or turning the map by hand pauses follow mode (resumes automatically)
    DisposableEffect(map) {
        // By distance, not by batched events (not every device batches them): a shaky tap keeps following
        val slop = ViewConfiguration.get(map.view.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        map.view.setOnTouchListener { _, ev ->
            camera.lastTouch = SystemClock.elapsedRealtime()
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                downX = ev.x; downY = ev.y
                // The gestures work in whole zoom levels; this step is not the rider's own
                val gliding = map.zooming
                map.endGlide()
                if (gliding) camera.knownZoom = map.zoomLevel
            }
            if (ev.actionMasked == MotionEvent.ACTION_MOVE && (ev.pointerCount > 1 || hypot(ev.x - downX, ev.y - downY) > slop)) camera.follow = false
            if (ev.actionMasked == MotionEvent.ACTION_MOVE || ev.actionMasked == MotionEvent.ACTION_UP) {
                camera.rotation.floatValue = map.currentRotation
            }
            false
        }
        onDispose { map.view.setOnTouchListener(null) }
    }
    LaunchedEffect(settings.crosshairSeconds) { camera.resumeAfterMs = settings.crosshairSeconds * 1000L }
    LaunchedEffect(map) { zoomKeys.collect { camera.manualZoom(it) } }
    // Zoom steps made while auto-zoom was off don't count as its offset
    LaunchedEffect(settings.autoZoom) { camera.zoomOffset = 0 }

    // Start at the last map position (until the first fix) and always at the last zoom level –
    // also after a map reload, as auto-zoom is optional
    LaunchedEffect(map) {
        settings.lastPosition()?.let { (lat, lon, z) ->
            val pos = LocationHub.state.value?.display
            if (pos == null) map.centerOn(lat, lon, z) else map.centerOn(pos.lat, pos.lon, z)
        }
    }
    LaunchedEffect(map) {
        while (true) { delay(15_000); camera.rememberPosition() }
    }

    // Track-up before riding off (option): no course yet → device compass. Once there is one the map keeps it while standing:
    // the compass is off by some degrees beside metal and magnets, and would turn the map at every stop
    val compass = camera.compass
    val noCourse by remember { LocationHub.state.map { it?.display?.headingDeg == null }.distinctUntilChanged() }.collectAsState(true)
    val compassOn = settings.compassWhenStanding && noCourse && camera.trackUp && camera.follow && compass.available
    DisposableEffect(compassOn) {
        if (compassOn) compass.start()
        onDispose { compass.stop() }
    }
    // After a replayed ride the shown pose is the ride's: start again from the next real fix – otherwise
    // the replay's last direction stays (arrow, turned map) until the rider moves
    val replaying by LocationHub.replayingRide.collectAsState()
    LaunchedEffect(replaying) { if (!replaying) camera.animation.forget() }

    // Smooth movement: one frame loop for all fixes. Each fix starts a new leg from where the map is towards the
    // pose expected at the next fix (no lag, no jumps); frames only read it – also at 10 Hz and in fast replays
    val follow = camera.follow
    val trackUp = camera.trackUp
    val applied = remember { arrayOfNulls<AppliedCamera>(1) } // no state: written for every frame
    LaunchedEffect(follow, trackUp, compassOn) {
        val animation = camera.animation
        var leg: NavState? = null
        var lastFrame = 0L
        while (true) {
            val s = LocationHub.state.value
            if (s == null) {
                // No fix yet: the compass can at least turn the map around its center
                coroutineScope {
                    val turning = if (compassOn) launch {
                        compass.heading.collect { h ->
                            if (h != null && abs(angleDiff(map.currentRotation.toDouble(), -h)) > 0.3) {
                                map.rotateTo(-h.toFloat()); camera.rotation.floatValue = map.currentRotation
                            }
                        }
                    } else null
                    LocationHub.state.first { it != null }
                    turning?.cancel()
                }
                continue
            }
            val useCompass = compassOn && s.display.headingDeg == null
            if (s !== leg) {
                leg = s
                animation.newLeg(s.display, s.predicted, LocationHub.publishedAtNanos, LocationHub.arrivalIntervalMs)
                if (useCompass) compass.setLocation(s.fix.lat, s.fix.lon, s.altitudeM)
                // Auto-zoom (option) is paused after a manual zoom and resumes only while riding (not when standing and looking around)
                if (camera.zoomPausedUntil != 0L && SystemClock.elapsedRealtime() >= camera.zoomPausedUntil && s.speedMps > 1.4) camera.zoomPausedUntil = 0L
            }
            val t = withFrameNanos { it }
            if (t - lastFrame < FRAME_NS) continue
            lastFrame = t
            // "Show on the map" (POI, track, search result) has just stopped following and moved the map: this loop still
            // runs until the next composition and would pull the map back to the rider
            if (camera.follow != follow) continue
            var pose = animation.at(t)
            if (useCompass) compass.heading.value?.let { pose = pose.copy(headingDeg = it) }
            if (follow && applied[0]?.follow == true) camera.noticeDoubleTap()
            if (follow) camera.leaveOverview()
            val zoom = if (settings.autoZoom && camera.zoomPausedUntil == 0L) (s.autoZoom + camera.zoomOffset).coerceIn(MIN_ZOOM, MAX_ZOOM) else null
            // Redraw only on a real change – standing still, the engine keeps the pose identical
            val next = AppliedCamera(pose, follow, trackUp, zoom, map.zoomLevel, map.height)
            val zoomDue = follow && (map.zooming || zoom != null && zoom != map.targetZoom)
            if (zoomDue || next.needsRedraw(applied[0])) {
                map.update(pose, follow, trackUp, zoom)
                camera.knownZoom = map.zoomLevel
                applied[0] = next.copy(mapZoom = camera.knownZoom)
            }
            camera.rotation.floatValue = map.currentRotation
            // Arrived: no frames until the next fix (with the compass: keep turning)
            if (animation.arrived(t) && !useCompass && !(follow && map.zooming)) LocationHub.state.first { it !== s }
        }
    }
}
