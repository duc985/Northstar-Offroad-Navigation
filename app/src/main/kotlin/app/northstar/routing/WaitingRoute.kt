package app.northstar.routing

import android.content.SharedPreferences
import androidx.core.content.edit
import app.northstar.core.search.NamedPlace

/**
 * A route that failed because routing files are missing, tried again once they are there. From the start of their download on
 * it is saved as well: when the app is closed meanwhile, the rider is asked at the next start instead ([restored]).
 */
internal data class WaitingRoute(
    /** Label of the router the rider picked. */
    val provider: String,
    val goal: RouteGoal,
    /** The routing files it needs. */
    val files: List<String>,
    /** Track followed when the rider asked for the route. */
    val followed: String? = null,
    /** Read after a restart: never starts by itself, the rider may want to go somewhere else by now. */
    val restored: Boolean = false,
) {
    fun write(p: SharedPreferences) = p.edit {
        putString("provider", provider); putString("files", files.joinToString(","))
        putString("name", goal.destination.name); putString("kind", goal.destination.kind)
        putString("lat", goal.destination.lat.toString()); putString("lon", goal.destination.lon.toString())
        putString("then_key", goal.then?.key); putBoolean("then_reversed", goal.then?.reversed == true)
        putString("then_along", goal.then?.alongM?.toString())
    }

    companion object {
        /** Preferences of their own: a download under way belongs to this device, not into the backup of the settings. */
        const val PREFS = "waitingRoute"

        fun read(p: SharedPreferences): WaitingRoute? {
            val name = p.getString("name", null) ?: return null
            val provider = p.getString("provider", null) ?: return null
            val lat = p.getString("lat", null)?.toDoubleOrNull() ?: return null
            val lon = p.getString("lon", null)?.toDoubleOrNull() ?: return null
            val files = p.getString("files", null).orEmpty().split(',').filter { it.isNotEmpty() }.ifEmpty { return null }
            val then = p.getString("then_key", null)?.let { RouteNavigator.TrackRef(it, p.getBoolean("then_reversed", false), p.getString("then_along", null)?.toDoubleOrNull()) }
            return WaitingRoute(provider, RouteGoal(NamedPlace(name, p.getString("kind", null).orEmpty(), lat, lon), then), files, restored = true)
        }

        fun clear(p: SharedPreferences) = p.edit { clear() }
    }
}
