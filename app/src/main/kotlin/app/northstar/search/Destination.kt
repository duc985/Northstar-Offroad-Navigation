package app.northstar.search

import android.content.Context
import android.content.SharedPreferences
import app.northstar.core.search.NamedPlace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The chosen destination (a search result). Kept app-wide and across restarts, so routing
 * (BRouter/GraphHopper, later) can start from it. Shown as a pin ([app.northstar.map.DestinationLayer])
 * and a card on the map ([app.northstar.screen.DestinationCard]).
 */
object Destination {
    private val _place = MutableStateFlow<NamedPlace?>(null)
    val place: StateFlow<NamedPlace?> = _place
    private var prefs: SharedPreferences? = null

    /** Loads the last destination (called once from NorthstarApp). */
    fun init(context: Context) {
        val p = context.getSharedPreferences("destination", Context.MODE_PRIVATE).also { prefs = it }
        val name = p.getString("name", null) ?: return
        val lat = p.degrees("lat")
        val lon = p.degrees("lon")
        if (lat.isFinite() && lon.isFinite()) _place.value = NamedPlace(name, p.getString("kind", "") ?: "", lat, lon)
    }

    /** Saved as text; older versions saved a Float, which moved the place by up to a metre – not the same one any more. */
    private fun SharedPreferences.degrees(key: String): Double = when (val v = all[key]) {
        is String -> v.toDoubleOrNull() ?: Double.NaN
        is Float -> v.toDouble()
        else -> Double.NaN
    }

    fun set(p: NamedPlace?) {
        _place.value = p
        prefs?.edit()?.apply {
            if (p == null) clear()
            else putString("name", p.name).putString("kind", p.kind).putString("lat", p.lat.toString()).putString("lon", p.lon.toString())
        }?.apply()
    }
}
