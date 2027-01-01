package app.northstar.fuel

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.northstar.core.Odometer
import app.northstar.core.TripHistory
import app.northstar.core.TripHistory.Kind
import app.northstar.location.LocationHub
import app.northstar.module.settingsPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Two trip meters (Trip 1, Trip 2) like on a motorcycle cockpit: count the kilometers ridden (every fix, also with
 * the screen off while the GPS service runs) until the rider resets one of them. Kept across app restarts.
 */
object TripMeters {
    /** Kilometers of Trip 1 and Trip 2. */
    data class State(val trip1Km: Double = 0.0, val trip2Km: Double = 0.0) {
        fun km(trip: Int) = if (trip == 1) trip1Km else trip2Km
    }

    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val odometer = Odometer()
    private var unsavedM = 0.0

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        val bytes = TripLog.savedBytes(context)
        prefs = context.settingsPrefs("trips")
        _state.value = State(prefs.getFloat("trip1Km", 0f).toDouble(), prefs.getFloat("trip2Km", 0f).toDouble())
        TripLog.open(context)
        TripLog.add(_state.value.let { TripHistory.Entry(System.currentTimeMillis(), Kind.START, it.trip1Km, it.trip2Km, found = "trip1Km" in prefs, bytes = bytes) })
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            LocationHub.state.filterNotNull().collect { s ->
                val f = s.fix
                if (f.simulated) return@collect // not ridden
                val m = odometer.add(f.lat, f.lon, f.speedMps, f.receivedAtMs)
                if (m > 0) add(m)
            }
        }
    }

    @Synchronized
    private fun add(m: Double) {
        val s = _state.value
        _state.value = s.copy(trip1Km = s.trip1Km + m / 1000, trip2Km = s.trip2Km + m / 1000)
        unsavedM += m
        if (unsavedM >= 100) save()
    }

    /** Sets the given [trips] (1, 2) back to 0, the others stay. */
    @Synchronized
    fun reset(trips: Set<Int>) {
        if (trips.isEmpty()) return
        val s = _state.value
        _state.value = State(if (1 in trips) 0.0 else s.trip1Km, if (2 in trips) 0.0 else s.trip2Km)
        save()
        _state.value.let { TripLog.add(TripHistory.Entry(System.currentTimeMillis(), Kind.RESET, it.trip1Km, it.trip2Km, s.trip1Km, s.trip2Km)) }
    }

    /** A settings file has replaced the saved trips; the app restarts right after this. */
    fun loaded() {
        if (!::prefs.isInitialized) return
        fun km(key: String) = prefs.getFloat(key, 0f).toDouble()
        TripLog.add(TripHistory.Entry(System.currentTimeMillis(), Kind.LOADED, km("trip1Km"), km("trip2Km")))
        TripLog.finish()
    }

    private fun save() {
        unsavedM = 0.0
        if (!::prefs.isInitialized) return
        val s = _state.value
        prefs.edit { putFloat("trip1Km", s.trip1Km.toFloat()); putFloat("trip2Km", s.trip2Km.toFloat()) }
    }
}
