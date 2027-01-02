package app.northstar.routing

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.nav.JoinPoint
import app.northstar.core.nav.NavState
import app.northstar.core.nav.courseDeg
import app.northstar.core.nav.isCurrent
import app.northstar.core.route.ParkedThere
import app.northstar.core.route.RerouteGate
import app.northstar.core.route.RerouteHold
import app.northstar.core.route.RoadBlock
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteGpx
import app.northstar.core.route.RouteGuidance
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.core.search.NamedPlace
import app.northstar.core.search.SearchCategory
import app.northstar.core.units
import app.northstar.download.DownloadHub
import app.northstar.download.Phase
import app.northstar.gpx.GpxRepository
import app.northstar.location.LocationHub
import app.northstar.location.Navigation
import app.northstar.module.RouteProvider
import app.northstar.modules.Modules
import app.northstar.search.Destination
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Navigation to the destination: asks the router the rider picked (a module's [RouteProvider] – offline or online,
 * never chosen automatically), puts the route into the track list as "Northstar route.gpx" and has the screen follow it.
 * The navigation engine then treats it like any track (snapping, curves, ETA …); [RouteGuidance] adds the turn
 * instructions. Off the route for a while → computed again from the position with the same router and profile.
 */
@android.annotation.SuppressLint("StaticFieldLeak") // application context only
object RouteNavigator {
    const val FILE_NAME = "Northstar route.gpx"
    /** Track key of the route in the track list. */
    const val KEY = "$FILE_NAME#0"

    /** The route being navigated. */
    class Active(
        val destination: NamedPlace,
        val provider: RouteProvider,
        val profile: RouteProfile,
        val route: Route,
        /** What was kept off when it was computed, with the road the rider found closed. */
        val avoid: RouteAvoid = RouteAvoid.NONE,
        /** Approach to a track's start: this track is followed on arrival. */
        val then: TrackRef? = null,
        /** Round a closed road on that track: where the rider left it ([RoadBlocked.rejoinedAt]). */
        val leftAtM: Double? = null,
        /** The rider picked it over the router's best one ([OtherRoute]): computed again it goes on along the same roads. */
        val chosen: Boolean = false,
    ) {
        val guidance = RouteGuidance(route)
        val goal = RouteGoal(destination, then)
    }

    /** A track in the list, with its direction; [alongM]: where along it the rider joins it (null = not known). */
    data class TrackRef(val key: String, val reversed: Boolean, val alongM: Double? = null) {
        fun isSame(other: TrackRef?) = other != null && key == other.key && reversed == other.reversed
    }

    /** The screen follows [key] (null = stop following the route) from [alongM] on; [n] makes every request new.
     * [leave]: a track too, not only the route. */
    data class FollowRequest(val key: String?, val n: Int, val reversed: Boolean = false, val alongM: Double? = null, val leave: Boolean = false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var app: Context? = null
    private var repo: GpxRepository? = null
    private var job: Job? = null
    /** The router at work. */
    private var computing: RouteProvider? = null
    /** The track its route leads to. */
    private var computingThen: TrackRef? = null
    private var gate = RerouteGate()
    private var hold = RerouteHold()
    private var parked = ParkedThere()
    private var requests = 0
    /** The route being computed replaces the one under way, from here. */
    private var rerouting = false
    private val wayBackCheck = WayBackCheck(scope)
    /** Which way back comes first ([WayBackCheck]). */
    internal val wayBack: StateFlow<WayBackCheck.Result> get() = wayBackCheck.result
    /** Navigation saved before a restart, continued with the first position. */
    private var resume: Saved? = null

    private val _active = MutableStateFlow<Active?>(null)
    val active: StateFlow<Active?> = _active.asStateFlow()

    /** Text while a route is computed ("Routing offline …"), else null. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** The destination the offline router just gave up on as too far, until the next route is computed. */
    private val _tooFar = MutableStateFlow<NamedPlace?>(null)
    val tooFar: StateFlow<NamedPlace?> = _tooFar.asStateFlow()

    /** Routing files the last route needs and the device doesn't have, until the next route is computed. */
    private val _missingFiles = MutableStateFlow<MissingFiles?>(null)
    val missingFiles: StateFlow<MissingFiles?> = _missingFiles.asStateFlow()

    /** The route that failed for missing files: tried again once they are there. */
    private var waiting: WaitingRoute? = null
    /** Downloads that were done before its router started: they didn't bring what it misses. */
    private var oldDownloads = emptySet<String>()

    private val _ready = MutableStateFlow<WaitingRoute?>(null)
    /** Its routing files are there, but the app was closed meanwhile: the screen asks whether to start it ([startReady], [dropReady]). */
    internal val ready: StateFlow<WaitingRoute?> = _ready.asStateFlow()

    /** A route asked for without a current position: started with the next one. */
    private var readyWithFix: WaitingRoute? = null

    /** The screen (one object per activity) that is open; null once the rider has closed the app – downloads go on without it. */
    @Volatile internal var screen: Any? = null

    /** Names of the routing files on the device. Reads the folder. */
    internal var storedFiles: () -> Set<String> = { Modules.mapCompanion?.stored()?.keys.orEmpty() }

    /**
     * The rider tapped "Offline" and then the download for this very route: go on without a third tap, unless they do
     * something else by now. A navigation to the destination before may still run: [start] replaces it, as with a tap
     * (and any newer request of the rider has dropped [waiting] already). Closed the app meanwhile: ask first.
     */
    private fun filesLoaded() {
        _missingFiles.value = null
        val w = waiting ?: return
        waiting = null
        if (w.restored || screen == null) { offer(w); return }
        WaitingRoute.clear(waitingPrefs())
        if (repo?.activeKey != w.followed || !isWanted(w)) return
        start(provider(w.provider) ?: return, w.goal.destination, w.goal.then)
    }

    /** Still the rider's destination. */
    private fun isWanted(w: WaitingRoute) = w.goal.then != null || Destination.place.value?.let { RouteGoal(it).isSame(w.goal) } == true

    /** Stays saved until it is answered. */
    private fun offer(w: WaitingRoute) {
        if (isWanted(w) && provider(w.provider) != null) _ready.value = w else WaitingRoute.clear(waitingPrefs())
    }

    /** The app was closed while the files for a route were loading: all there by now, or the download is offered again. */
    internal suspend fun restoreWaiting() {
        val w = WaitingRoute.read(waitingPrefs()) ?: return
        val old = finishedDownloads()
        val missing = withContext(Dispatchers.IO) { val stored = runCatching(storedFiles).getOrDefault(emptySet()); w.files.filter { it !in stored } }
        // The rider was faster
        if (waiting != null || _ready.value != null || WaitingRoute.read(waitingPrefs()) != w) return
        if (missing.isEmpty()) { offer(w); return }
        if (!isWanted(w)) { WaitingRoute.clear(waitingPrefs()); return }
        waiting = w.copy(files = missing)
        oldDownloads = old
        _missingFiles.value = MissingFiles(missing, w.goal)
    }

    /** "Start route" for the [ready] one; without a position yet it starts with the first one. */
    fun startReady() {
        val w = _ready.value ?: return
        dropReady()
        val p = provider(w.provider) ?: return
        // A navigation from before the restart would be continued with that same position
        resume = null
        if (currentFix() != null) start(p, w.goal.destination, w.goal.then) else startWithFix(w)
    }

    /** An older position may be from before the app was closed, or from where the GPS was lost. */
    internal fun currentFix() = LocationHub.state.value?.fix?.takeIf { it.isCurrent(SystemClock.elapsedRealtime()) }

    private fun startWithFix(w: WaitingRoute) {
        cancelRouting()
        readyWithFix = w
        _busy.value = "Waiting for GPS …"
        _messages.tryEmit("No GPS right now – the route starts as soon as there is a position")
    }

    /** The rider doesn't want the [ready] route any more. */
    fun dropReady() {
        _ready.value = null
        WaitingRoute.clear(waitingPrefs())
    }

    /** "Not now" for the missing files: no question after a restart. Loaded later while the app is open, the route still starts. */
    fun forgetWaiting() = WaitingRoute.clear(waitingPrefs())

    private fun finishedDownloads() = DownloadHub.jobs.value.filter { it.phase == Phase.DONE }.map { it.id }.toSet()

    internal fun provider(label: String) = providers().firstOrNull { it.label == label }

    /** The routers that are switched on. */
    internal var providers: () -> List<RouteProvider> = { Modules.enabled.value.mapNotNull { it.routeProvider } }

    /** The time the pauses between two routes are measured with. */
    internal var clock: () -> Long = { SystemClock.elapsedRealtime() }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Short messages for the rider (no route, arrived …) – shown by the screen. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _follow = MutableStateFlow<FollowRequest?>(null)
    val followRequest: StateFlow<FollowRequest?> = _follow.asStateFlow()

    private var carriedOut = 0
    /**
     * True once per request, for the screen that carries it out. A rebuilt screen sees the last request again – the rider
     * may follow another track by then.
     */
    fun takeRequest(r: FollowRequest): Boolean = (r.n > carriedOut).also { if (it) carriedOut = r.n }

    private val _profile = MutableStateFlow(RouteProfile.ROAD)
    /** Profile for the next route (kept across restarts). */
    val profile: StateFlow<RouteProfile> = _profile.asStateFlow()

    private val _avoid = MutableStateFlow(RouteAvoid.NONE)
    /** What to keep off ("Avoid motorways", "Avoid toll roads", "Avoid bad ways") and "Prefer curvy roads", for every route and recalculation (kept across restarts). */
    val avoid: StateFlow<RouteAvoid> = _avoid.asStateFlow()

    /** Called once from NorthstarApp. */
    fun init(context: Context) {
        app = context
        repo = GpxRepository(context)
        val prefs = context.getSharedPreferences("routing", Context.MODE_PRIVATE)
        _profile.value = RouteProfile.entries.firstOrNull { it.name == prefs.getString("profile", null) } ?: RouteProfile.ROAD
        _avoid.value = RouteAvoid(prefs.getBoolean(AVOID_MOTORWAYS, false), prefs.getBoolean(AVOID_TOLLS, false), prefs.getBoolean(AVOID_BAD_WAYS, false), curvy = prefs.getBoolean(CURVY, false))
        TrackDetour.init(context)
        restore(context)
        scope.launch { LocationHub.state.collect { s -> if (s != null) onNavigation(s) } }
        scope.launch { _missingFiles.collectLatest { m -> if (m != null) {
            awaitFiles(DownloadHub.jobs, m.names, oldDownloads) { waiting?.write(waitingPrefs()) }
            filesLoaded()
        } } }
        scope.launch { restoreWaiting() }
    }

    /** The navigation under way when the app was closed goes on with the first position. */
    internal fun restore(context: Context) {
        _active.value = null
        resume = if (routeFile().exists()) Saved.read(context.getSharedPreferences("routing", Context.MODE_PRIVATE)) else null
        if (resume == null) routeFile().delete()
    }

    fun setProfile(p: RouteProfile) {
        _profile.value = p
        app?.getSharedPreferences("routing", Context.MODE_PRIVATE)?.edit { putString("profile", p.name) }
    }

    fun setAvoid(a: RouteAvoid) {
        _avoid.value = a
        app?.getSharedPreferences("routing", Context.MODE_PRIVATE)?.edit {
            putBoolean(AVOID_MOTORWAYS, a.motorways); putBoolean(AVOID_TOLLS, a.tolls); putBoolean(AVOID_BAD_WAYS, a.badWays); putBoolean(CURVY, a.curvy)
        }
    }

    /**
     * Route from the current position to [destination] with [provider] – the rider tapped its button.
     * With [then] the route leads to a track's start, and that track is followed on arrival.
     * To a fuel station, the track followed so far is kept in mind for the way back ([TrackDetour]).
     */
    fun start(provider: RouteProvider, destination: NamedPlace, then: TrackRef? = null) {
        val fix = currentFix()
        if (fix == null) {
            // Replaces what the rider asked for before, as a computed route does
            _tooFar.value = null; _missingFiles.value = null; waiting = null; dropReady()
            startWithFix(WaitingRoute(provider.label, RouteGoal(destination, then), emptyList(), repo?.activeKey))
            return
        }
        val fuel = then == null && destination.kind == SearchCategory.FUEL.kind
        val leaving = if (fuel) TrackDetour.leaving(repo?.activeKey, _active.value) else null
        val distanceM = distanceMeters(GeoPoint(fix.lat, fix.lon), GeoPoint(destination.lat, destination.lon))
        note("start ${provider.label} ${if (then != null) "to a track" else if (fuel) "to fuel" else "to a place"}, ${distanceM.toInt()} m, leaves a track: ${leaving != null}")
        // Already there: a router finds no route over a few metres, and none is needed. A fuel station may be chosen only when it is
        // in sight, after the rider turned off: the way there still counts, or the way back to the track would be missing
        if (distanceM < if (fuel) AT_FUEL_M else NEAR_M) {
            if (leaving != null && (LocationHub.state.value?.match?.distanceToTrackM ?: 0.0) > NEAR_M) {
                // Ends following like an arrival does, and the card "Back to track" comes
                endRoute()
                TrackDetour.begin(leaving, provider.label)
                Destination.set(null)
                _messages.tryEmit("You are at ${destination.name} – “Back to track” leads you back")
                _follow.value = FollowRequest(null, ++requests, leave = true)
                return
            }
            if (then == null) { _messages.tryEmit("You are already at ${destination.name}"); return }
            leaveStation(then)
            stop()
            _messages.tryEmit("At the track – following ${destination.name}")
            _follow.value = FollowRequest(then.key, ++requests, then.reversed, then.alongM)
            return
        }
        compute(provider, destination, _profile.value, GeoPoint(fix.lat, fix.lon), fix.courseDeg, reroute = false, then, leaving)
    }

    /** The rider doesn't want to wait: ends the computation, not a navigation that is under way. */
    fun cancelRouting() {
        if (job?.isActive == true) note("routing cancelled")
        job?.cancel(); job = null
        readyWithFix = null
        _busy.value = null
        runCatching { computing?.cancel() }
    }

    /** Ends the navigation: the route leaves the track list (and is no longer followed), and its destination the map. */
    fun stop() {
        (_active.value?.goal ?: Saved.read(prefs())?.goal)?.let(::forgetDestination)
        endRoute()
    }

    /** The rider takes the destination off the map: a navigation there ends, one that leads back to a track goes on. */
    fun removeDestination() {
        Destination.set(null)
        val then = if (_busy.value != null) computingThen else (_active.value?.goal ?: Saved.read(prefs())?.goal)?.then
        note("destination removed, the navigation goes on: ${then != null}")
        if (then == null) endRoute()
    }

    /** The route to [goal] is over: its pin and card go too, unless the rider has chosen another destination meanwhile. */
    private fun forgetDestination(goal: RouteGoal) {
        if (goal.then == null && Destination.place.value?.let { RouteGoal(it).isSame(goal) } == true) Destination.set(null)
    }

    private fun endRoute() {
        cancelRouting()
        if (_active.value == null && !routeFile().exists()) return
        note("navigation ended")
        _active.value = null
        resume = null
        routeFile().delete()
        Saved.clear(prefs())
        _follow.value = FollowRequest(null, ++requests)
    }

    private fun compute(
        provider: RouteProvider, destination: NamedPlace, profile: RouteProfile, from: GeoPoint, heading: Double?,
        reroute: Boolean, then: TrackRef?, /** The track the rider leaves for this route. */ leaving: TrackDetour.Left? = null,
        /** Road found closed on this navigation. */ blocked: List<GeoPoint> = emptyList(), leftAtM: Double? = null,
        /** The line of the route the rider chose ([Active.chosen]), read off the main thread. */ along: (() -> List<TrackPoint>)? = null,
    ) {
        job?.cancel()
        readyWithFix = null
        _tooFar.value = null
        // Recalculating the route under way leaves alone what the rider is loading for the next one
        if (!reroute || waiting == null) { _missingFiles.value = null; waiting = null; oldDownloads = finishedDownloads() }
        // The rider asked for another route: the one before is not asked for any more
        if (!reroute) dropReady()
        _busy.value = if (reroute) "Recalculating ${provider.label.lowercase()} …" else "Routing ${provider.label.lowercase()} …"
        val avoid = _avoid.value.toward(destination.kind).copy(blocked = blocked)
        computing = provider; computingThen = then
        rerouting = reroute
        job = scope.launch {
            try {
                wayBackCheck.stop()
                val to = GeoPoint(destination.lat, destination.lon); val closed = avoid.copy(blocked = RoadBlock.clearOf(avoid.blocked, from))
                val route = runRouter {
                    val chosen = along?.invoke()?.takeIf { it.size >= 2 }
                    ontoTrack(if (chosen == null) provider.route(from, to, profile, heading, closed) else routeAlong(chosen, provider, from, to, profile, heading, closed), then)
                }
                if (!reroute) parked = ParkedThere()
                val next = Active(destination, provider, profile, route, avoid, then, leftAtM, chosen = along != null)
                // Not after a restart: the gate is not made for this router yet
                take(next, leaving, again = reroute && _active.value != null)
                note("route ready, again: $reroute, ${next.guidance.lengthM.toInt()} m")
                // The red warning or the card is gone at this moment: say that it worked
                if (!reroute && then != null) _messages.tryEmit("Follow the blue route: ${units.longDistance(next.guidance.lengthM)} to ${destination.name}")
            } catch (e: RoutingException) {
                note("no route, again: $reroute, files missing: ${e.missingFiles.size}, too far: ${e.tooFar}")
                if (e.missingFiles.isNotEmpty() && !reroute) waiting = WaitingRoute(provider.label, RouteGoal(destination, then), e.missingFiles, repo?.activeKey)
                if (!reroute || waiting == null) {
                    _missingFiles.value = e.missingFiles.takeIf { it.isNotEmpty() }?.let { MissingFiles(it, RouteGoal(destination, then)) }
                }
                if (e.tooFar && !provider.online) _tooFar.value = destination
                _messages.tryEmit(if (e.missingFiles.isNotEmpty()) missingFilesText(then) else e.message ?: "No route")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // A module error must never stop the navigation
                Log.e("RouteNavigator", "routing failed", e)
                _messages.tryEmit("Routing failed: ${e.message?.take(80) ?: e.javaClass.simpleName}")
            } finally {
                // Cancelled for a newer route: that one is busy now
                if (job == null || job === coroutineContext[Job]) { _busy.value = null; computing = null }
            }
        }
    }

    private fun compareWaysBack(s: NavState) = wayBackCheck.update(
        TrackDetour.back.value, GeoPoint(s.fix.lat, s.fix.lon),
        idle = _busy.value == null && resume == null && readyWithFix == null && (wayBackCheck.hold || _active.value == null && s.speedMps < STANDING_MPS),
        { providers().firstOrNull { !it.online } }, _profile.value, _avoid.value,
    )

    /** The choice of the ways back is [open] in a dialog, maybe on the way to the station: compared from here, at once. */
    internal fun choosingWayBack(open: Boolean) {
        val s = LocationHub.state.value
        // An answer for another place goes first, one for here stays
        if (open) s?.let(::compareWaysBack)
        wayBackCheck.hold = open
        if (open) s?.let(::compareWaysBack)
    }

    /** The computed route [a] is the one to follow from now on. */
    private suspend fun take(a: Active, leaving: TrackDetour.Left? = null, /** The route under way, computed again: the pauses go on growing. */ again: Boolean = false) {
        withContext(Dispatchers.IO) { routeFile().writeText(RouteGpx.write(a.route, "Route: ${a.destination.name}")) }
        if (!again) gate = RerouteGate(minIntervalMs = if (a.provider.online) 60_000 else 20_000)
        gate.routed(clock())
        hold = RerouteHold()
        leaving?.let { TrackDetour.begin(it, a.provider.label) }
        a.then?.let(::leaveStation)
        val before = _active.value?.goal
        _active.value = a
        // On to a track instead: the route before is over
        if (before?.isSame(a.goal) == false) forgetDestination(before)
        Saved(a.destination, a.provider.label, a.profile, a.then, a.avoid.blocked, a.leftAtM, a.chosen).write(prefs())
        _follow.value = FollowRequest(KEY, ++requests)
    }

    /**
     * Only computes ([RoadBlocked] and [OtherRoute] show the result before the rider takes it): nothing changes for the
     * navigation under way, except that it isn't computed again meanwhile. [ask] runs off the main thread and gets what to
     * avoid for the router; [done] gets its answer or the reason why there is none, never after [cancelRouting].
     */
    internal fun <T> preview(text: String, provider: RouteProvider, avoid: RouteAvoid, from: GeoPoint, ask: CoroutineScope.(RouteAvoid) -> T, done: (Result<T>) -> Unit) {
        cancelRouting()
        _busy.value = text
        computing = provider; computingThen = _active.value?.then
        rerouting = false
        job = scope.launch {
            val result = try {
                wayBackCheck.stop()
                Result.success(runRouter { ask(avoid.copy(blocked = RoadBlock.clearOf(avoid.blocked, from))) })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e !is RoutingException) Log.e("RouteNavigator", "routing failed", e)
                Result.failure(e)
            }
            _busy.value = null; computing = null
            done(result)
        }
    }

    /** The rider takes the route of a [preview]. */
    internal fun accept(a: Active) {
        cancelRouting()
        _tooFar.value = null; _missingFiles.value = null; waiting = null; dropReady()
        parked = ParkedThere()
        job = scope.launch {
            try { take(a) } catch (e: java.io.IOException) { Log.e("RouteNavigator", "route not written", e); _messages.tryEmit("The route could not be saved") }
        }
    }

    /** "Update route": the route under way with the profile and the avoid options chosen since. */
    fun update() {
        val a = _active.value ?: return
        val fix = currentFix()
        if (fix == null) { _messages.tryEmit("No GPS right now – try again when there is a position"); return }
        val here = GeoPoint(fix.lat, fix.lon)
        compute(a.provider, a.destination, _profile.value, here, fix.courseDeg, reroute = true, a.then, blocked = RoadBlocked.stillClosed(a), leftAtM = a.leftAtM)
    }

    /** Every navigation result: arrived? off the route long enough to compute it again? */
    private fun onNavigation(s: NavState) {
        TrackDetour.onNavigation(s)
        compareWaysBack(s)
        readyWithFix?.let { w ->
            readyWithFix = null; _busy.value = null
            // Following something else by now: the rider changed their mind
            if (isWanted(w) && (w.restored || repo?.activeKey == w.followed)) provider(w.provider)?.let { start(it, w.goal.destination, w.goal.then) }
            return
        }
        resume?.let { r -> if (_busy.value == null) { resume = null; resume(r, s) }; return }
        val a = _active.value ?: return
        if (!following(a) || _busy.value != null && !rerouting) return
        // Also while the route is computed again: just then the rider has left it
        RoadBlocked.onNavigation(a, s)
        (TrackDetour.rejoinedAt(a, s) ?: RoadBlocked.rejoinedAt(a, s))?.let { trackReached(a, a.then!!.copy(alongM = it)); return }
        if (_busy.value != null) return
        val m = s.match ?: return
        val isParked = parked.update(distanceMeters(GeoPoint(s.fix.lat, s.fix.lon), GeoPoint(a.destination.lat, a.destination.lon)), s.speedMps, s.fix.receivedAtMs)
        if (m.remainingM < ARRIVED_M || a.then == null && (isParked || isAtFuel(a.destination, s))) {
            val then = a.then
            if (then == null) {
                arrived(a.destination)
            } else {
                trackReached(a, a.route.ontoTrackM?.let { then.copy(alongM = it) } ?: then)
            }
            return
        }
        val now = clock()
        // Refuelling, parking, rolling to the destination: no new route (the gate starts anew afterwards)
        val here = GeoPoint(s.fix.lat, s.fix.lon)
        val quiet = hold.update(
            s.speedMps, nearStop = m.offTrack && StopFinder.isAtStop(here),
            toDestinationM = distanceMeters(here, GeoPoint(a.destination.lat, a.destination.lon)), now,
        )
        if (gate.update(m.offTrack && !quiet, now)) {
            gate.again(now)
            recalculate(a, s)
        }
    }

    /** The route leaves the list and the track is followed. */
    private fun trackReached(a: Active, then: TrackRef) {
        note("track reached")
        _messages.tryEmit("Track reached – following ${a.destination.name}")
        cancelRouting()
        _active.value = null
        routeFile().delete()
        Saved.clear(prefs())
        _follow.value = FollowRequest(then.key, ++requests, then.reversed, then.alongM)
    }

    /** Short: Android cuts a toast after two lines. The button is on the destination's card, or in the dialog the rider came from. */
    internal fun missingFilesText(then: TrackRef?) =
        if (then == null) "Routing files missing – tap “Download routing files”"
        else "Routing files missing – open “Start” or “Back to track” again to download them"

    private fun arrived(destination: NamedPlace) {
        note("arrived")
        _messages.tryEmit("Arrived: ${destination.name}")
        stop()
    }

    /**
     * Standing at the fuel station the rider left the track for. The end of the route is on the road, often not where they
     * ride in: without this the route would still lead to the station when they leave it.
     */
    private fun isAtFuel(destination: NamedPlace, s: NavState): Boolean {
        if (destination.kind != SearchCategory.FUEL.kind || TrackDetour.state.value == null || s.speedMps >= STANDING_MPS) return false
        val here = GeoPoint(s.fix.lat, s.fix.lon)
        val d = distanceMeters(here, GeoPoint(destination.lat, destination.lon))
        return d < AT_FUEL_M || d < NEAR_M && StopFinder.isAtStop(here)
    }

    /**
     * Back to the track that was left for a fuel station, with the router that led there. [to]: one of the
     * two places in [TrackDetour.back], as the rider saw it on the button. Then the track is followed again in the same direction.
     */
    fun backToTrack(to: JoinPoint) {
        val fix = LocationHub.state.value?.fix
        if (fix == null) { _messages.tryEmit("No GPS position yet – wait for GPS, then try again"); return }
        val left = TrackDetour.state.value ?: return
        val then = left.track.copy(alongM = to.alongM)
        val p = provider(left.provider)
        // Switched off meanwhile: with the track followed again its red warning leads back, with a router to choose
        if (p == null) { leaveStation(then); stop(); _follow.value = FollowRequest(then.key, ++requests, then.reversed, then.alongM) }
        else start(p, NamedPlace(left.name, "Back to track", to.lat, to.lon), then)
    }

    /** On the way back to the track left ([then]) the station is not the destination any more; while there is no such way yet, it stays. */
    private fun leaveStation(then: TrackRef) {
        val station = Destination.place.value?.takeIf { it.kind == SearchCategory.FUEL.kind } ?: return
        if (then.isSame(TrackDetour.state.value?.track) || LocationHub.state.value?.let { isNear(station, it) } == true) Destination.set(null)
    }

    /** Off the route: the same navigation from here. */
    internal fun recalculate(a: Active, s: NavState) {
        val here = GeoPoint(s.fix.lat, s.fix.lon)
        compute(a.provider, a.destination, a.profile, here, s.fix.courseDeg, reroute = true, a.then, blocked = RoadBlocked.stillClosed(a), leftAtM = a.leftAtM, along = if (a.chosen) ({ a.route.points }) else null)
    }

    /** The router's [route] to the track [then]: over a roundabout at its end it goes on with the track. Not on the main thread. */
    internal fun ontoTrack(route: Route, then: TrackRef?): Route = repo?.let { OntoTrack(it.folder).join(route, then) } ?: route

    /** True while the engine follows this route (the screen may not have swapped in a new one yet). */
    fun following(a: Active): Boolean {
        if (repo?.activeKey != KEY) return false
        val (track, reversed) = Navigation.followed
        return track != null && !reversed && track.points.size == a.route.points.size
    }

    private fun isNear(p: NamedPlace, s: NavState) = distanceMeters(GeoPoint(s.fix.lat, s.fix.lon), GeoPoint(p.lat, p.lon)) < NEAR_M

    /** The app was restarted during a navigation: computed again from here with the same router, if it is still on. */
    private fun resume(r: Saved, s: NavState) {
        // Switched off on arrival, before the end of the route: there is no way to compute over a few metres
        if (r.then == null && (isAtFuel(r.destination, s) || isNear(r.destination, s) && TrackDetour.state.value == null)) { arrived(r.destination); return }
        val provider = provider(r.provider)
        // Its destination stays: the rider can pick another router there
        if (provider == null) { endRoute(); return }
        compute(provider, r.destination, r.profile, GeoPoint(s.fix.lat, s.fix.lon), s.fix.courseDeg, reroute = true, r.then, blocked = RoadBlock.afterRestart(r.blocked, GeoPoint(s.fix.lat, s.fix.lon)), leftAtM = r.leftAtM, along = if (r.chosen) ::savedLine else null)
    }

    /** The route from before the restart. */
    private fun savedLine(): List<TrackPoint> = runCatching { routeFile().inputStream().use { GpxParser.parse(it) }.tracks.first().points }.getOrDefault(emptyList())

    /** What is needed to continue a navigation after a restart (the route itself is computed again). */
    private class Saved(val destination: NamedPlace, val provider: String, val profile: RouteProfile, val then: TrackRef?, val blocked: List<GeoPoint>, val leftAtM: Double?, val chosen: Boolean) {
        val goal get() = RouteGoal(destination, then)

        fun write(p: SharedPreferences) = p.edit {
            putString("dest_name", destination.name); putString("dest_kind", destination.kind)
            putString("dest_lat", destination.lat.toString()); putString("dest_lon", destination.lon.toString())
            putString("provider", provider); putString("route_profile", profile.name)
            putString("then_key", then?.key); putBoolean("then_reversed", then?.reversed == true)
            putString("then_along", then?.alongM?.toString())
            putString("blocked", RoadBlock.write(blocked).ifEmpty { null }); putString("left_at", leftAtM?.toString()); putBoolean("chosen", chosen)
        }

        companion object {
            private val KEYS = listOf("dest_name", "dest_kind", "dest_lat", "dest_lon", "provider", "route_profile", "then_key", "then_reversed", "then_along", "blocked", "left_at", "chosen")

            fun read(p: SharedPreferences): Saved? {
                val name = p.getString("dest_name", null) ?: return null
                val lat = p.getString("dest_lat", null)?.toDoubleOrNull() ?: return null
                val lon = p.getString("dest_lon", null)?.toDoubleOrNull() ?: return null
                val provider = p.getString("provider", null) ?: return null
                val profile = RouteProfile.entries.firstOrNull { it.name == p.getString("route_profile", null) } ?: return null
                val then = p.getString("then_key", null)?.let { TrackRef(it, p.getBoolean("then_reversed", false), p.getString("then_along", null)?.toDoubleOrNull()) }
                return Saved(NamedPlace(name, p.getString("dest_kind", null).orEmpty(), lat, lon), provider, profile, then, RoadBlock.read(p.getString("blocked", null)), p.getString("left_at", null)?.toDoubleOrNull()?.takeIf { it.isFinite() }, p.getBoolean("chosen", false))
            }

            fun clear(p: SharedPreferences) = p.edit { for (k in KEYS) remove(k) }
        }
    }

    /** For the system log: what the navigation did and why, without places or names – a tester can send it. */
    private fun note(text: String) { Log.i("RouteNavigator", text) }

    private fun prefs() = app!!.getSharedPreferences("routing", Context.MODE_PRIVATE)

    private fun waitingPrefs() = app!!.getSharedPreferences(WaitingRoute.PREFS, Context.MODE_PRIVATE)

    private fun routeFile() = File(File(app!!.filesDir, "gpx").apply { mkdirs() }, FILE_NAME)

    private const val AVOID_MOTORWAYS = "avoid_motorways"
    private const val AVOID_TOLLS = "avoid_tolls"
    private const val AVOID_BAD_WAYS = "avoid_bad_ways"
    private const val CURVY = "curvy"

    /** Closer to the end of the route than this: arrived. */
    private const val ARRIVED_M = 30.0
    /** Closer to the destination than this when routing starts: no route needed. */
    internal const val NEAR_M = 150.0
    /** Standing this close to a fuel station (its middle on the map) is being there. */
    private const val AT_FUEL_M = 60.0
    internal const val STANDING_MPS = 1.0
}
