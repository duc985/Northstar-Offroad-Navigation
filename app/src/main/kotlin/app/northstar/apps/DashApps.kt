package app.northstar.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An app that can be started from the launcher: its launcher activity and the name shown under the icon. */
data class LaunchableApp(val component: ComponentName, val label: String)

/**
 * The apps dashboard's favorite apps (second dashboard, screen/AppsDashboard.kt), kept in prefs "dashApps" as
 * flattened component names in the rider's order. Only apps with a launcher icon are offered (manifest `<queries>`).
 */
object DashApps {
    private const val PREFS = "dashApps"
    private const val KEY = "favorites"
    /** More would not fit as glove-sized tiles beside the map on a 7" tablet. */
    const val MAX = 12

    private val _favorites = MutableStateFlow<List<ComponentName>>(emptyList())
    val favorites: StateFlow<List<ComponentName>> = _favorites.asStateFlow()
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null).orEmpty()
        _favorites.value = saved.lines().mapNotNull { ComponentName.unflattenFromString(it.trim()) }
    }

    fun add(context: Context, app: ComponentName) {
        if (app in _favorites.value || _favorites.value.size >= MAX) return
        save(context, _favorites.value + app)
    }

    fun remove(context: Context, app: ComponentName) = save(context, _favorites.value - app)

    /** Moves an app one place to the left (-1) or right (+1). */
    fun move(context: Context, app: ComponentName, by: Int) {
        val list = _favorites.value.toMutableList()
        val i = list.indexOf(app)
        val j = i + by
        if (i < 0 || j !in list.indices) return
        list[i] = list[j].also { list[j] = app }
        save(context, list)
    }

    private fun save(context: Context, list: List<ComponentName>) {
        _favorites.value = list
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, list.joinToString("\n") { it.flattenToString() }) }
    }

    /** All apps with a launcher icon except Northstar itself, sorted by name. */
    fun installed(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { LaunchableApp(ComponentName(it.activityInfo.packageName, it.activityInfo.name), it.loadLabel(pm).toString()) }
            .distinctBy { it.component }
            .sortedBy { it.label.lowercase() }
    }

    /** Name and icon of a favorite; null when the app was uninstalled meanwhile. */
    fun describe(context: Context, app: ComponentName): Pair<String, Drawable>? = try {
        val pm = context.packageManager
        val info = pm.getActivityInfo(app, 0)
        info.loadLabel(pm).toString() to info.loadIcon(pm)
    } catch (_: Exception) {
        null
    }

    /** Starts the app (or brings it to the front where it was left); false when it is gone. */
    fun launch(context: Context, app: ComponentName): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        )
        true
    } catch (_: Exception) {
        false
    }
}
