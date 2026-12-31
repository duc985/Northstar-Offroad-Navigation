package app.northstar.routing

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.Track
import app.northstar.core.nav.JoinPoint
import app.northstar.core.nav.LeftTrack
import app.northstar.core.nav.NavState
import app.northstar.core.nav.TrackJoin
import app.northstar.core.nav.TrackRejoin
import app.northstar.location.LocationHub
import app.northstar.location.Navigation
import app.northstar.routing.RouteNavigator.TrackRef
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The track the rider left for a fuel station, kept until it is followed again or they don't want it any more. Survives a
 * restart: many devices lose their power with the ignition. Main thread only.
 */
object TrackDetour {
    /** [track]: with the place where the rider turned off; [provider]: label of the router they picked for the way to the station. */
    data class State(val track: TrackRef, val name: String, val provider: String)

    /** The ways back from the current position; [nearest]: null where that is the turn-off anyway. */
    data class Back(val turnOff: JoinPoint, val nearest: JoinPoint?, /** So much of the track [nearest] leaves out; negative: is ridden again. */ val skippedM: Double)

    /** The track to be left once the route to the station is there; [points]: null = not at hand. */
    class Left internal constructor(internal val track: TrackRef, internal val name: String, internal val points: Track?)

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    private val _back = MutableStateFlow<Back?>(null)
    /** Null without a position, or while the track isn't read yet. */
    val back: StateFlow<Back?> = _back.asStateFlow()

    private var prefs: SharedPreferences? = null
    private var left: LeftTrack? = null
    private var savedAlongM: Double? = null
    private var rejoin: TrackRejoin? = null
    private var rejoinTo: TrackRef? = null
    /** Where [back] was worked out. */
    private var backAt: GeoPoint? = null

    internal fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        left = null; _back.value = null
        _state.value = read(prefs!!)
    }

    /**
     * What a route to a fuel station leaves: the followed track [activeKey], or the one the rider is on the way to. Null
     * without a track, and also when one was left before – that one stays in mind while they ride to another station.
     */
    internal fun leaving(activeKey: String?, active: RouteNavigator.Active?): Left? {
        if (activeKey != null && activeKey != RouteNavigator.KEY) {
            val (track, reversed) = Navigation.followed
            val along = LocationHub.state.value?.match?.alongM
            if (track == null || along == null) return null
            return Left(TrackRef(activeKey, reversed, along), track.name.ifBlank { activeKey.substringBeforeLast(".gpx#") }, track)
        }
        val then = active?.then?.takeIf { activeKey == RouteNavigator.KEY } ?: return null
        // On the way back already: the turn-off is known better
        if (then.isSame(_state.value?.track)) return null
        return Left(then, active.destination.name, null)
    }

    internal fun begin(l: Left, provider: String) {
        left = l.points?.let { LeftTrack(it, l.track.reversed, l.track.alongM ?: 0.0) }
        _back.value = null
        set(State(l.track, l.name, provider))
        LocationHub.state.value?.let(::onNavigation)
    }

    /** The track itself, from the track list; needed after a restart. */
    internal fun bind(track: Track) {
        val s = _state.value ?: return
        if (left?.track === track) return
        val along = left?.alongM ?: s.track.alongM ?: TrackJoin.start(track, s.track.reversed, null, null)?.alongM ?: 0.0
        left = LeftTrack(track, s.track.reversed, along)
        backAt = null
        LocationHub.state.value?.let(::onNavigation)
    }

    internal fun onNavigation(s: NavState) {
        val l = left ?: return
        val state = _state.value ?: return
        val here = GeoPoint(s.fix.lat, s.fix.lon)
        l.update(here, s.speedMps, s.fix.accuracyM)
        // Standing, the position wanders: the two buttons must not change places under the rider's finger
        val settled = _back.value != null && s.speedMps < RouteNavigator.STANDING_MPS && backAt?.let { distanceMeters(it, here) < SETTLED_M } == true
        if (!settled) {
            val nearest = l.nearest(here)
            _back.value = Back(l.turnOff(here), nearest, nearest?.let(l::skippedM) ?: 0.0)
            backAt = here
        }
        // Not with every fix
        if (savedAlongM.let { it == null || abs(it - l.alongM) >= SAVE_M }) set(state.copy(track = state.track.copy(alongM = l.alongM)))
    }

    /**
     * On the way back, but the rider just goes on along the track: where on it they are, else null. [s]: a position on the
     * route of [active].
     */
    internal fun rejoinedAt(active: RouteNavigator.Active, s: NavState): Double? {
        val l = left ?: return null
        val then = active.then?.takeIf { it.isSame(_state.value?.track) } ?: return null
        val r = rejoin?.takeIf { rejoinTo == then } ?: TrackRejoin(l.reversed, then.alongM ?: l.alongM, l.alongM).also { rejoin = it; rejoinTo = then }
        return l.alongM.takeIf { r.update(l.alongM.takeIf { l.onTrack }, active.route, s.match?.takeIf { m -> !m.offTrack }?.doneM, l.isClose) }
    }

    /** The track is followed again, or another one, or the rider doesn't want to go back. */
    fun forget() {
        if (_state.value == null) return
        left = null
        _state.value = null; _back.value = null; savedAlongM = null
        rejoin = null; rejoinTo = null
        prefs?.edit { clear() }
    }

    /** A GPX file got another name: its keys changed ([move]). */
    internal fun renamed(context: Context, move: (String) -> String) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.getString("key", null)?.let { k -> p.edit { putString("key", move(k)) } }
        _state.value?.let { _state.value = it.copy(track = it.track.copy(key = move(it.track.key))) }
    }

    private fun set(s: State) {
        _state.value = s
        savedAlongM = s.track.alongM
        prefs?.edit {
            putString("key", s.track.key); putBoolean("reversed", s.track.reversed); putString("along", s.track.alongM?.toString())
            putString("name", s.name); putString("provider", s.provider); putLong("at", System.currentTimeMillis())
        }
    }

    private fun read(p: SharedPreferences): State? {
        val key = p.getString("key", null) ?: return null
        // From another ride: nobody wants to be led back there days later
        if (System.currentTimeMillis() - p.getLong("at", 0) > FORGET_MS) { p.edit { clear() }; return null }
        val track = TrackRef(key, p.getBoolean("reversed", false), p.getString("along", null)?.toDoubleOrNull()?.takeIf { it.isFinite() })
        return State(track, p.getString("name", null).orEmpty(), p.getString("provider", null).orEmpty())
    }

    /** Of their own: a ride under way belongs to this device, not into the backup of the settings. */
    private const val PREFS = "trackDetour"
    private const val SAVE_M = 100.0
    private const val SETTLED_M = 25.0
    /** Refuelled in the evening, back to the track the next morning. */
    private const val FORGET_MS = 36 * 3_600_000L
}
