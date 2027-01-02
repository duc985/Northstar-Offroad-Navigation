package app.northstar.routing

import android.os.SystemClock
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.Track
import app.northstar.core.nav.LeftTrack
import app.northstar.core.nav.NavState
import app.northstar.core.nav.TrackRejoin
import app.northstar.core.nav.courseDeg
import app.northstar.core.nav.isCurrent
import app.northstar.core.nav.poseAt
import app.northstar.core.route.RoadBlock
import app.northstar.core.route.RoutingException
import app.northstar.core.search.NamedPlace
import app.northstar.location.LocationHub
import app.northstar.location.Navigation
import app.northstar.module.RouteProvider
import app.northstar.routing.RouteNavigator.TrackRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Road blocked": a way round the next stretch of the route or track under way. It is computed and shown first, because it
 * can be very long; only [take] changes the navigation. On a route it leads to the same destination, on a track to the place
 * behind the closed stretch, where the track is followed again. Main thread only.
 */
object RoadBlocked {
    sealed interface State {
        data object Searching : State
        /** [extraM]: longer than the way that is closed; [totalM]: of the route, to the destination or back to the track. */
        class Found internal constructor(val extraM: Double, val totalM: Double, internal val route: RouteNavigator.Active, /** To be left for it. */ internal val track: Track?) : State
        class None internal constructor(val reason: String) : State
    }

    private val _state = MutableStateFlow<State?>(null)
    /** Null = nothing asked for. */
    val state: StateFlow<State?> = _state.asStateFlow()

    /** Looks for the way round the next [stretchM] with [provider]. [key] and [name]: what is followed. */
    fun search(provider: RouteProvider, key: String, name: String, stretchM: Double) {
        _state.value = null
        val s = LocationHub.state.value
        val m = s?.match
        val (track, reversed) = Navigation.followed
        if (s == null || !s.fix.isCurrent(SystemClock.elapsedRealtime())) { _state.value = State.None("No GPS right now. Try again when there is a position."); return }
        if (m == null || track == null || m.offTrack) { _state.value = State.None("You are not on the ${if (key == RouteNavigator.KEY) "route" else "track"} right now."); return }
        val here = GeoPoint(s.fix.lat, s.fix.lon)
        val a = RouteNavigator.active.value?.takeIf { key == RouteNavigator.KEY }
        // After a restart, until the route is there again
        if (a == null && key == RouteNavigator.KEY) { _state.value = State.None("The route is not ready yet. Try again in a moment."); return }
        val blocked = RoadBlock.ahead(track, m.alongM, reversed, stretchM, here, a?.destination?.takeIf { a.then == null }?.let { GeoPoint(it.lat, it.lon) })
        val goal = if (a != null) Goal(a.destination, a.then, m.remainingM) else behind(track, m.alongM, reversed, stretchM, key, name)
        if (blocked.isEmpty() || goal == null) { _state.value = State.None("The closed stretch reaches to the end. There is no way round it."); return }
        // A road found closed before stays closed
        val avoid = RouteNavigator.avoid.value.toward(goal.place.kind).copy(blocked = (a?.avoid?.blocked.orEmpty() + blocked).distinct())
        _state.value = State.Searching
        val profile = a?.profile ?: RouteNavigator.profile.value
        val to = GeoPoint(goal.place.lat, goal.place.lon)
        // Behind the detour it goes on along the route the rider picked, not back to the router's best one
        val chosen = a?.takeIf { it.chosen }?.route?.points
        RouteNavigator.preview("Finding a way round …", provider, avoid, here, { closed ->
            RouteNavigator.ontoTrack(if (chosen == null) provider.route(here, to, profile, s.fix.courseDeg, closed) else routeAlong(chosen, provider, here, to, profile, s.fix.courseDeg, closed), goal.then)
        }) { result ->
            _state.value = result.fold(
                { route ->
                    if (RoadBlock.isOn(route.points, blocked)) State.None("There is no other way.")
                    else RouteNavigator.Active(goal.place, provider, profile, route, avoid, goal.then, if (a != null) a.leftAtM else m.alongM, chosen = chosen != null)
                        .let { State.Found(it.guidance.lengthM - goal.directM, it.guidance.lengthM, it, track.takeIf { a == null }) }
                },
                { e -> State.None(reason(e, provider)) },
            )
        }
    }

    private class Goal(val place: NamedPlace, val then: TrackRef?, /** The closed way there. */ val directM: Double)

    private fun behind(track: Track, alongM: Double, reversed: Boolean, stretchM: Double, key: String, name: String): Goal? {
        val to = RoadBlock.rejoinM(track, alongM, reversed, stretchM) ?: return null
        val p = track.poseAt(to)
        return Goal(NamedPlace(name, "Back to track", p.lat, p.lon), TrackRef(key, reversed, to), kotlin.math.abs(to - alongM))
    }

    private fun reason(e: Throwable, provider: RouteProvider) = when {
        e is RoutingException && e.missingFiles.isNotEmpty() -> "Routing files are missing for this area. Load them with the map."
        e is RoutingException -> e.message ?: "There is no other way."
        else -> "${provider.label} routing failed."
    }

    /** The rider takes the way round. */
    fun take() {
        val f = _state.value as? State.Found ?: return
        _state.value = null
        ridden = RoadBlock.Ridden(f.route.avoid.blocked)
        f.track?.let { way = null; bind(f.route, it) }
        RouteNavigator.accept(f.route)
    }

    // ---- on the way round ----

    private class Way(val then: TrackRef, track: Track, leftAtM: Double) {
        val left = LeftTrack(track, then.reversed, leftAtM)
        val rejoin = TrackRejoin(then.reversed, then.alongM ?: leftAtM, leftAtM)
    }

    private var way: Way? = null
    private var ridden = RoadBlock.Ridden(emptyList())

    /** The [track] that [a] leads round a closed stretch of; after a restart it comes from the track list. */
    internal fun bind(a: RouteNavigator.Active, track: Track) {
        val then = a.then ?: return
        val leftAt = a.leftAtM ?: return
        if (way?.then != then || way?.left?.track !== track) way = Way(then, track, leftAt)
    }

    internal fun onNavigation(a: RouteNavigator.Active, s: NavState) {
        if (ridden.blocked != a.avoid.blocked) ridden = RoadBlock.Ridden(a.avoid.blocked)
        ridden.update(GeoPoint(s.fix.lat, s.fix.lon))
    }

    /** For a route computed again: whoever rode through it knows that the road is open. */
    internal fun stillClosed(a: RouteNavigator.Active): List<GeoPoint> =
        if (ridden.through && ridden.blocked == a.avoid.blocked) emptyList() else a.avoid.blocked

    /**
     * On the way round, but the rider goes on along the track, through the closed stretch or behind it: where on it they are,
     * else null. Not already where the route turns off: the barrier may be a little further on.
     */
    internal fun rejoinedAt(a: RouteNavigator.Active, s: NavState): Double? {
        val w = way?.takeIf { a.leftAtM != null && it.then == a.then } ?: return null
        val l = w.left
        l.update(GeoPoint(s.fix.lat, s.fix.lon), s.speedMps, s.fix.accuracyM)
        return l.alongM.takeIf { w.rejoin.update(l.alongM.takeIf { l.onTrack }, a.route, s.match?.takeIf { m -> !m.offTrack }?.doneM) }
    }

    /** The rider keeps the way they have, or closes the window while it is computed. */
    fun drop() {
        if (_state.value == State.Searching) RouteNavigator.cancelRouting()
        _state.value = null
    }
}
