package app.northstar.apps

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The one widget on the apps dashboard (weather, music player, messenger …): Northstar hosts it like a launcher
 * does. The widget's own app draws and updates it in its own process – Northstar itself opens no connection for it.
 * Its id is kept in prefs "dashWidget"; the host only listens while the apps dashboard is on screen.
 */
object DashWidget {
    /** Own file, not "dashApps": that one is in the settings backup, a widget id is only valid in this installation. */
    private const val PREFS = "dashWidget"
    private const val KEY = "widgetId"
    /** Any fixed number: identifies Northstar's widget host towards the system. */
    private const val HOST_ID = 0x4E53

    private var host: AppWidgetHost? = null
    private val _id = MutableStateFlow(AppWidgetManager.INVALID_APPWIDGET_ID)
    /** Bound widget id, or [AppWidgetManager.INVALID_APPWIDGET_ID] for none. */
    val id: StateFlow<Int> = _id.asStateFlow()
    private var loaded = false

    fun host(context: Context): AppWidgetHost =
        host ?: AppWidgetHost(context.applicationContext, HOST_ID).also { host = it }

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Gone (app uninstalled, data restored on another device): forget it
        _id.value = if (saved != AppWidgetManager.INVALID_APPWIDGET_ID && info(context, saved) != null) saved else {
            if (saved != AppWidgetManager.INVALID_APPWIDGET_ID) runCatching { host(context).deleteAppWidgetId(saved) }
            AppWidgetManager.INVALID_APPWIDGET_ID
        }
    }

    fun info(context: Context, id: Int): AppWidgetProviderInfo? =
        runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(id) }.getOrNull()

    /** Widgets meant for a home screen, sorted by app and widget name. */
    fun providers(context: Context): List<AppWidgetProviderInfo> {
        val pm = context.packageManager
        return AppWidgetManager.getInstance(context).installedProviders
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .sortedWith(compareBy({ appLabel(context, it.provider).lowercase() }, { it.loadLabel(pm).lowercase() }))
    }

    fun appLabel(context: Context, provider: ComponentName): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationInfo(provider.packageName, 0).loadLabel(pm).toString()
    }.getOrDefault(provider.packageName)

    /** A new widget id from Northstar's host; [bindIfAllowed] or the system's bind dialog then ties it to a widget. */
    fun allocate(context: Context): Int = host(context).allocateAppWidgetId()

    fun bindIfAllowed(context: Context, id: Int, provider: ComponentName): Boolean =
        runCatching { AppWidgetManager.getInstance(context).bindAppWidgetIdIfAllowed(id, provider) }.getOrDefault(false)

    /** The widget asks to be set up first (unless setting up is optional, Android 12+). */
    fun needsConfigure(info: AppWidgetProviderInfo): Boolean =
        info.configure != null && !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0)

    /** Shows [id] on the dashboard, replacing (and freeing) the one before. */
    fun use(context: Context, id: Int) {
        val old = _id.value
        if (old != AppWidgetManager.INVALID_APPWIDGET_ID && old != id) runCatching { host(context).deleteAppWidgetId(old) }
        _id.value = id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt(KEY, id) }
    }

    /** Frees an id that was allocated but not used (bind refused, setup cancelled). */
    fun discard(context: Context, id: Int) {
        if (id != _id.value) runCatching { host(context).deleteAppWidgetId(id) }
    }

    fun clear(context: Context) {
        val old = _id.value
        if (old == AppWidgetManager.INVALID_APPWIDGET_ID) return
        runCatching { host(context).deleteAppWidgetId(old) }
        _id.value = AppWidgetManager.INVALID_APPWIDGET_ID
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { remove(KEY) }
    }

    fun startListening(context: Context) = runCatching { host(context).startListening() }
    fun stopListening(context: Context) = runCatching { host(context).stopListening() }

    /** Tells the widget how much room it has (dp), so it picks a fitting layout. */
    fun resize(view: AppWidgetHostView, widthDp: Float, heightDp: Float) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
            } else {
                @Suppress("DEPRECATION")
                view.updateAppWidgetSize(null, widthDp.toInt(), heightDp.toInt(), widthDp.toInt(), heightDp.toInt())
            }
        }
    }
}
