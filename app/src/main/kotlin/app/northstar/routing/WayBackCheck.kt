package app.northstar.routing

import android.util.Log
import app.northstar.core.GeoPoint
import app.northstar.core.nav.LeftTrack
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.module.RouteProvider
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The nearest point of the track in a straight line may be the longer way by road: the road leads to the place where the
 * rider turned off and from there back along the track. Computed once with the offline router while they stand at the
 * station, or when they open the choice on the way there ([hold]); it only decides which button of "Back to track" comes first. Without an answer the nearest point does.
 */
internal class WayBackCheck(private val scope: CoroutineScope) {
    enum class Result { UNKNOWN, CHECKING, OWN_WAY, VIA_TURN_OFF }

    private val _result = MutableStateFlow(Result.UNKNOWN)
    val result: StateFlow<Result> = _result.asStateFlow()
    private var asked: TrackDetour.Back? = null
    private var job: Job? = null
    private var router: RouteProvider? = null
    /** The choice is open while riding: compared once, then the order stays, or the buttons change places under the rider's finger. */
    var hold = false

    /** Every position. [idle]: no route is computed, and the rider stands without one or has the choice open. */
    fun update(back: TrackDetour.Back?, here: GeoPoint, idle: Boolean, offline: () -> RouteProvider?, profile: RouteProfile, avoid: RouteAvoid) {
        if (asked?.isLike(back) == false && (!hold || back == null)) { cancel(); asked = null; _result.value = Result.UNKNOWN }
        val to = back?.nearest ?: return
        if (asked != null || !idle || back.turnOff.distanceM < RouteNavigator.NEAR_M || !LeftTrack.nearestFirst(back.skippedM)) return
        asked = back
        val p = offline() ?: return
        router = p
        _result.value = Result.CHECKING
        val j = scope.launch {
            _result.value = try {
                val route: Route = runRouter { p.route(here, GeoPoint(to.lat, to.lon), profile, null, avoid) }
                if (LeftTrack.leadsVia(route.points, back.turnOff)) Result.VIA_TURN_OFF else Result.OWN_WAY
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No files, no way: the rider hears about it when they ask for the route
                Log.i("WayBackCheck", "no answer: ${e.javaClass.simpleName}")
                Result.UNKNOWN
            }
        }
        job = j
        // The rider waits for the buttons
        scope.launch { delay(PATIENCE_MS); if (job === j && j.isActive) cancel() }
    }

    /** Ends the computation and waits for the router: it does one route at a time. */
    suspend fun stop() { val j = job; cancel(); j?.join() }

    private fun cancel() {
        val j = job ?: return
        job = null
        if (!j.isActive) return
        j.cancel()
        runCatching { router?.cancel() }
        if (_result.value == Result.CHECKING) _result.value = Result.UNKNOWN
    }

    private fun TrackDetour.Back.isLike(b: TrackDetour.Back?): Boolean {
        val a = nearest ?: return false; val c = b?.nearest ?: return false
        return abs(a.alongM - c.alongM) < SAME_M && abs(turnOff.alongM - b.turnOff.alongM) < SAME_M
    }

    private companion object {
        const val PATIENCE_MS = 5_000L
        const val SAME_M = 100.0
    }
}
