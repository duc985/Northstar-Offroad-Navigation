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
        val lat = p.getFloat("lat", Float.NaN).toDouble()
        val lon = p.getFloat("lon", Float.NaN).toDouble()
        if (lat.isFinite() && lon.isFinite()) _place.value = NamedPlace(name, p.getString("kind", "") ?: "", lat, lon)
    }

    fun set(p: NamedPlace?) {
        _place.value = p
        prefs?.edit()?.apply {
            if (p == null) clear()
            else putString("name", p.name).putString("kind", p.kind).putFloat("lat", p.lat.toFloat()).putFloat("lon", p.lon.toFloat())
        }?.apply()
    }
}
