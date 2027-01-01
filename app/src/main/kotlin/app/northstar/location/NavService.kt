package app.northstar.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.northstar.MainActivity
import app.northstar.R
import app.northstar.core.CalmThread
import app.northstar.core.gpx.Track
import app.northstar.core.nav.RealRide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import app.northstar.modules.Modules

/**
 * Foreground service: keeps GPS reception alive even when the screen is off or
 * another app is in the foreground. Publishes fixes to [LocationHub].
 */
class NavService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var gps: GpsLocation
    private var replayJob: Job? = null
    /** What a module says it does, e.g. "Recording ride · 42.3 km". */
    private var moduleText: String? = null

    override fun onCreate() {
        super.onCreate()
        gps = GpsLocation(this, onSwitched = ::showNotification)
        createChannel()
        instance = this
        // Modules may say what they do in the notification (e.g. "Recording ride · 42.3 km")
        scope.launch {
            Modules.notificationText
                .distinctUntilChanged()
                .collect { text ->
                    moduleText = text
                    showNotification()
                }
        }
    }

    /** The notification again with its current text. */
    private fun showNotification() {
        if (foregroundStarted && instance === this) getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always first: a service started with startForegroundService() must call this in time – even if it
        // is going to stop right away (stopping before it would crash the app)
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: SecurityException) {
            // Android 14+: a location service may only start while Northstar is visible. If Northstar went to the
            // background in the meantime, fulfil the start with a short service and stop – GPS starts again
            // when Northstar comes back to the front.
            if (Build.VERSION.SDK_INT >= 34) {
                runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) }
            }
            stopSelf()
            return START_NOT_STICKY
        }
        foregroundStarted = true
        if (!wanted && intent?.action != ACTION_QUIT) { stopSelf(); return START_NOT_STICKY }
        when (intent?.action) {
            ACTION_QUIT -> {
                // Only reachable through our own notification (the service is not exported)
                LocationHub.requestQuit()
                stopSelf()
            }
            ACTION_SIMULATE -> pendingReplay?.let { startReplay(it) }.also { pendingReplay = null }
            ACTION_STOP_SIMULATION -> stopReplay()
            else -> if (replayJob == null) gps.start(Navigation::onFix)
        }
        // Not sticky: after a crash the service must not keep GPS running without any UI
        return START_NOT_STICKY
    }

    private fun startReplay(replay: FixSource) {
        replayJob?.cancel()
        LocationHub.setSimulating(true)
        // The receiver goes on: once it says that the rider is really under way, the arrow must be where they are
        val real = RealRide()
        gps.start { fix ->
            if (replayJob != null && real.update(fix)) {
                stopReplay()
                Toast.makeText(this, "You are riding – simulation ended, GPS is back", Toast.LENGTH_LONG).show()
            }
        }
        replayJob = replay.start(scope, Navigation::onFix) { stopReplay() }
    }

    private fun stopReplay() {
        replayJob?.cancel()
        replayJob = null
        LocationHub.setSimulating(false)
        gps.start(Navigation::onFix)
        showNotification()
    }

    override fun onDestroy() {
        if (instance === this) { instance = null; foregroundStarted = false }
        gps.stop()
        LastPosition.flush()
        replayJob?.cancel()
        LocationHub.setSimulating(false)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Navigation", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // "Quit" closes the whole app (service + activity). Goes to the non-exported service, so no
        // other app can trigger it.
        val stop = PendingIntent.getService(
            this, 1, Intent(this, NavService::class.java).setAction(ACTION_QUIT), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav)
            .setContentTitle("Northstar is running")
            .setContentText(notificationText(moduleText, gps.isOn()))
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Quit", stop)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "nav"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_SIMULATE = "app.northstar.SIMULATE"
        private const val ACTION_STOP_SIMULATION = "app.northstar.STOP_SIMULATION"
        private const val ACTION_QUIT = "app.northstar.QUIT"

        /** Hand-over within the same process (tracks are large, don't serialize them into an Intent). */
        @Volatile private var pendingReplay: FixSource? = null

        /** Whether GPS should run; a start request still on its way checks this and stops itself. */
        @Volatile private var wanted = false
        @Volatile private var instance: NavService? = null
        @Volatile private var foregroundStarted = false

        private val main = Handler(Looper.getMainLooper())
        private var request: Runnable? = null

        /**
         * Android is only asked once the main thread keeps up again ([CalmThread]): from then on the service has ten seconds
         * for startForeground(), or Android kills the app. The screen starts GPS while it is being built for the first time,
         * and on a very slow device single steps after that take longer (12 s in an emulator without acceleration). Main thread.
         */
        fun start(context: Context) {
            wanted = true
            if (request != null) return
            val app = context.applicationContext
            val calm = CalmThread(SystemClock.uptimeMillis())
            val tick = object : Runnable {
                override fun run() {
                    if (wanted && !calm.tick(SystemClock.uptimeMillis())) { main.postDelayed(this, CalmThread.TICK_MS); return }
                    request = null
                    if (wanted) ask(app)
                }
            }
            request = tick
            main.postDelayed(tick, CalmThread.TICK_MS)
        }

        /** Northstar leaves the front: Android may refuse a start that is still waiting for its turn later on. Main thread. */
        fun startNow(context: Context) {
            val r = request ?: return
            main.removeCallbacks(r)
            request = null
            if (wanted) ask(context.applicationContext)
        }

        private fun ask(context: Context) {
            // Android refuses the start if Northstar has just gone to the background (e.g. opened behind the lock
            // screen at boot): no crash – GPS starts when Northstar comes to the front
            try {
                context.startForegroundService(Intent(context, NavService::class.java))
            } catch (e: IllegalStateException) {
                Log.w("NavService", "GPS service not started", e)
            }
        }

        /**
         * Stops GPS and the service. Never via stopService(): if a start request hasn't reached the service
         * yet, that would stop it before startForeground() and Android kills the app
         * (ForegroundServiceDidNotStartInTimeException). The service stops itself instead.
         */
        fun stop(context: Context) {
            wanted = false
            val s = instance
            if (s != null && foregroundStarted) s.stopSelf()
        }

        fun simulate(context: Context, track: Track, speedKmh: Double = 40.0) = replay(context, TrackReplay(track, speedKmh))

        /** Positions from [source] instead of GPS until it ends, [stopSimulation], or the GPS says that the rider is riding ([RealRide]). */
        fun replay(context: Context, source: FixSource) {
            wanted = true
            pendingReplay = source
            context.startForegroundService(Intent(context, NavService::class.java).setAction(ACTION_SIMULATE))
        }

        fun stopSimulation(context: Context) {
            context.startForegroundService(Intent(context, NavService::class.java).setAction(ACTION_STOP_SIMULATION))
        }
    }
}

/** Second line of the notification: what a module does, else whether there can be GPS at all. */
internal fun notificationText(module: String?, locationOn: Boolean): String = module ?: if (locationOn) "GPS active" else "Location is off – no GPS"
