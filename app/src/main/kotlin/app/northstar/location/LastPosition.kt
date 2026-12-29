package app.northstar.location

import android.content.Context
import androidx.core.content.edit
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.LastFix
import app.northstar.core.nav.LastFixKeeper

/**
 * The last position measured by the GPS for the emergency card, also from before a restart (logic: core [LastFixKeeper]).
 * In prefs of its own, not in the settings backup: it says nothing about another device.
 * Not to be mixed up with Settings.lastPosition(), the place the map opens at.
 */
object LastPosition {
    private const val KEY = "fix"
    private var keeper = LastFixKeeper(null) {}

    val last: LastFix? @Synchronized get() = keeper.last

    @Synchronized
    fun init(context: Context) {
        val prefs = context.getSharedPreferences("lastFix", Context.MODE_PRIVATE)
        keeper = LastFixKeeper(prefs.getString(KEY, null)) { prefs.edit { putString(KEY, it) } }
    }

    @Synchronized
    internal fun onFix(fix: GpsFix, altitudeM: Double?) = keeper.onFix(fix, altitudeM)

    /** The GPS stops: keep the very last fix. */
    @Synchronized
    internal fun flush() = keeper.flush()
}
