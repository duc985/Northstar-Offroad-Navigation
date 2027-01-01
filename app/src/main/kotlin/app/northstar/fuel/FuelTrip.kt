package app.northstar.fuel

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.northstar.core.FuelGauge
import app.northstar.core.Odometer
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
import java.time.LocalDate

/**
 * Fuel estimate for the dashboard: counts the kilometers ridden since the last fill-up and today
 * (from every fix, also with the screen off while the GPS service runs) and turns them into fuel
 * left and range with the tank size and consumption the rider set. Kept across app restarts.
 */
object FuelTrip {
    data class State(val tankL: Double, val litersPer100Km: Double, val sinceRefuelKm: Double, val todayKm: Double, val bikeRangeKm: Double? = null) {
        val gauge get() = FuelGauge(tankL, litersPer100Km, sinceRefuelKm, bikeRangeKm)
    }

    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(State(15.0, 5.0, 0.0, 0.0))
    val state: StateFlow<State> = _state.asStateFlow()
    private val odometer = Odometer()
    private var day = ""
    private var unsavedM = 0.0

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.settingsPrefs("fuel")
        day = prefs.getString("day", "") ?: ""
        _state.value = State(
            tankL = prefs.getFloat("tankL", 15f).toDouble().coerceIn(1.0, 60.0),
            litersPer100Km = prefs.getFloat("lPer100", 5f).toDouble().coerceIn(1.0, 20.0),
            sinceRefuelKm = prefs.getFloat("sinceRefuelKm", 0f).toDouble(),
            todayKm = if (day == today()) prefs.getFloat("todayKm", 0f).toDouble() else 0.0,
        )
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
        val d = today()
        val s = _state.value
        val todayKm = if (d == day) s.todayKm else 0.0
        day = d
        _state.value = s.copy(sinceRefuelKm = s.sinceRefuelKm + m / 1000, todayKm = todayKm + m / 1000)
        unsavedM += m
        if (unsavedM >= 100) save()
    }

    /** Tank filled up: the distance since the last fill-up starts again at 0. */
    @Synchronized
    fun refuel() { _state.value = _state.value.copy(sinceRefuelKm = 0.0); save() }

    @Synchronized
    fun setTank(liters: Double) { _state.value = _state.value.copy(tankL = liters.coerceIn(1.0, 60.0)); save() }

    @Synchronized
    fun setConsumption(lPer100: Double) { _state.value = _state.value.copy(litersPer100Km = lPer100.coerceIn(1.0, 20.0)); save() }

    /** Range the bike reports (WunderLINQ), null = none: the estimate counts again. Not saved. */
    @Synchronized
    fun setBikeRange(km: Double?) { if (_state.value.bikeRangeKm != km) _state.value = _state.value.copy(bikeRangeKm = km) }

    private fun save() {
        unsavedM = 0.0
        if (!::prefs.isInitialized) return
        val s = _state.value
        prefs.edit {
            putFloat("tankL", s.tankL.toFloat()); putFloat("lPer100", s.litersPer100Km.toFloat())
            putFloat("sinceRefuelKm", s.sinceRefuelKm.toFloat()); putFloat("todayKm", s.todayKm.toFloat())
            putString("day", day)
        }
    }

    private fun today() = LocalDate.now().toString()
}
