package app.northstar.cameratest

import android.content.Context

/** A camera that was connected before: only its name and address are needed to wake it. */
data class Known(val name: String, val address: String, val lastConnected: Long)

/** Remembered on the device, so that a sleeping camera can be woken after a restart of the app too. */
object KnownCameras {
    private fun prefs(context: Context) = context.getSharedPreferences("known", Context.MODE_PRIVATE)

    fun save(context: Context, name: String, address: String) =
        prefs(context).edit().putString(name, "$address|${System.currentTimeMillis()}").apply()

    fun all(context: Context): List<Known> = prefs(context).all.mapNotNull { (name, v) ->
        val p = (v as? String)?.split('|') ?: return@mapNotNull null
        Known(name, p[0], p.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null)
    }.sortedByDescending { it.lastConnected }

    fun clear(context: Context) = prefs(context).edit().clear().apply()
}
