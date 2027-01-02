package app.northstar.routing

import android.os.SystemClock
import app.northstar.core.GeoPoint
import app.northstar.core.gpx.Track
import app.northstar.core.nav.courseDeg
import app.northstar.core.nav.isCurrent
import app.northstar.core.route.RoadBlock
import app.northstar.core.route.RouteChoice
import app.northstar.core.route.RoutingException
import app.northstar.location.LocationHub
import app.northstar.location.Navigation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ensureActive

/**
 * "Other route": a second way to the destination of the route under way, with the same router. Both are shown first, only
 * [take] changes the navigation. Main thread only.
 */
object OtherRoute {
    sealed interface State {
        /** What is still to go of the route under way; null = not known. */
        val current: Track?

        class Searching internal constructor(override val current: Track) : State
        /** [other]: the second route from the same place. */
        class Found internal constructor(override val current: Track, val other: Track, internal val route: RouteNavigator.Active) : State
        class None internal constructor(val reason: String, override val current: Track? = null) : State
    }

    private val _state = MutableStateFlow<State?>(null)
    /** Null = nothing asked for. */
    val state: StateFlow<State?> = _state.asStateFlow()

    fun search() {
        val s = LocationHub.state.value
        val m = s?.match
        val a = RouteNavigator.active.value
        val track = Navigation.followed.first
        _state.value = null
        if (s == null || !s.fix.isCurrent(SystemClock.elapsedRealtime())) { _state.value = State.None("No GPS right now. Try again when there is a position."); return }
        // After a restart, until the route is there again
        if (a == null || track == null || !RouteNavigator.following(a)) { _state.value = State.None("The route is not ready yet. Try again in a moment."); return }
        if (m == null || m.offTrack) { _state.value = State.None("You are not on the route right now."); return }
        val rest = RouteChoice.rest(track, m.alongM)
        if (rest == null) { _state.value = State.None(NO_OTHER); return }
        val here = GeoPoint(s.fix.lat, s.fix.lon)
        val to = GeoPoint(a.destination.lat, a.destination.lon)
        val avoid = RouteNavigator.avoid.value.toward(a.destination.kind).copy(blocked = RoadBlocked.stillClosed(a))
        _state.value = State.Searching(rest)
        RouteNavigator.preview("Looking for another route …", a.provider, avoid, here, { closed ->
            val routes = a.provider.routes(here, to, a.profile, s.fix.courseDeg, closed).onEach { ensureActive() }.toList()
            // The router's best one is the other one for whoever rides the second
            RouteChoice.other(rest.points, routes.filter { !RoadBlock.isOn(it.points, closed.blocked) })?.let { RouteNavigator.ontoTrack(it, a.then) to (it !== routes.first()) }
        }) { result ->
            _state.value = result.fold(
                { found ->
                    if (found == null) State.None(NO_OTHER, rest)
                    else State.Found(rest, found.first.toTrack("Other route"), RouteNavigator.Active(a.destination, a.provider, a.profile, found.first, avoid, a.then, a.leftAtM, chosen = found.second))
                },
                { e -> State.None((e as? RoutingException)?.message ?: "${a.provider.label} routing failed.", rest) },
            )
        }
    }

    /** The rider takes the other route. False = they rode on past the place where it turns off: it is looked for again from here. */
    fun take(): Boolean {
        val f = _state.value as? State.Found ?: return false
        val fix = RouteNavigator.currentFix()
        if (fix == null || !RouteChoice.isOn(f.other.points, GeoPoint(fix.lat, fix.lon), MAX_BESIDE_M)) { search(); return false }
        _state.value = null
        RouteNavigator.accept(f.route)
        return true
    }

    /** The rider keeps the route, or closes the window while another one is computed. */
    fun drop() {
        if (_state.value is State.Searching) RouteNavigator.cancelRouting()
        _state.value = null
    }

    private const val NO_OTHER = "No second route here that is really different."
    private const val MAX_BESIDE_M = 60.0
}
