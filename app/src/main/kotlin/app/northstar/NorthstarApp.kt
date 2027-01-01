package app.northstar

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import androidx.core.content.ContextCompat
import app.northstar.crash.CrashLog
import app.northstar.module.AppStarter
import app.northstar.module.awaitReady
import app.northstar.module.storageReady
import app.northstar.settings.applyUnits
import org.mapsforge.map.android.graphics.AndroidGraphicFactory

/**
 * Start work of the app. Normally it runs right here; only when the device is still locked after a restart (the
 * early start of "Start with the device") it waits until the device is unlocked: the settings live in storage that
 * is locked until then. The same with the shared storage, which comes a moment later: modules look for their files there
 * when they are switched on.
 */
class NorthstarApp : Application(), AppStarter {
    private var started = false

    override fun onCreate() {
        super.onCreate()
        // The offline router computes in a process of its own (module brouter): nothing of the app may start there a second time
        if (getProcessName() != packageName) return
        CrashLog.install(this)
        if (getSystemService(UserManager::class.java)?.isUserUnlocked != false) { startWithStorage(); return }
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { unregisterReceiver(this); startWithStorage() }
            },
            IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** The start work right away, or as soon as the shared storage is there (the screen does not wait for this). */
    private fun startWithStorage() {
        if (storageReady()) { ensureStarted(); return }
        kotlin.concurrent.thread(name = "storage-wait") {
            awaitReady { storageReady() }
            ContextCompat.getMainExecutor(this).execute { ensureStarted() }
        }
    }

    /** Runs the start work once. Main thread. */
    override fun ensureStarted() {
        if (started) return
        started = true
        CrashLog.load(this)
        AndroidGraphicFactory.createInstance(this)
        // A newer settings file from the sync folder – before anything reads the settings
        app.northstar.settings.SettingsSync.takeIncoming(this)
        // Kilometers or miles, °C or °F – before anything shows or announces a distance
        app.northstar.settings.Settings(this).applyUnits(this)
        // Where the GPS last was, for the emergency card – before the first new fix
        app.northstar.location.LastPosition.init(this)
        // Switch on the feature modules that were on (e.g. a recording continues)
        app.northstar.modules.Modules.init(this)
        // Kilometers since the last fill-up for the dashboard's fuel estimate
        app.northstar.fuel.FuelTrip.init(this)
        // Trip 1 / Trip 2 on the dashboard
        app.northstar.fuel.TripMeters.init(this)
        // Own pace on paved and unpaved stretches for the arrival at the end of the track
        app.northstar.location.RidePace.init()
        app.northstar.search.Destination.init(this)
        // Navigation to the destination (routes from the routing modules)
        app.northstar.routing.RouteNavigator.init(this)
        // Every change of a setting goes into the settings file in the sync folder
        app.northstar.settings.SettingsSync.init(this)
        // Load the geoid grid (GPS height → sea level) before the first fix needs it
        kotlin.concurrent.thread(name = "geoid") { app.northstar.core.Geoid.heightM(0.0, 0.0) }
    }
}
