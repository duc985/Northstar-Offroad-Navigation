package app.northstar.obd

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import app.northstar.core.obd.BikeData
import app.northstar.core.obd.BikeFeed
import app.northstar.fuel.FuelTrip

/**
 * Values of a BMW from the WunderLINQ app on the same device: rpm, engine temperature, voltage and range. That app holds the
 * Bluetooth connection and passes the values on as a broadcast; Northstar only listens. An alternative to the OBD2 adapter,
 * shown in the same places ([ObdHub.state]); fault codes are not part of it. Main thread.
 */
object WunderLinqData {
    private const val DATA = "com.blackboxembedded.wunderlinq.ACTION_PERFORMANCE_DATA_AVAILABLE"
    private const val DISCONNECTED = "com.blackboxembedded.bluetooth.le.ACTION_GATT_DISCONNECTED"
    private const val CHECK_MS = 1_000L

    private var context: Context? = null
    private var feed = BikeFeed()
    private val handler = Handler(Looper.getMainLooper())

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Extras of another app: a broken bundle must not stop anything
            runCatching {
                when (intent.action) {
                    DATA -> {
                        val extras = intent.extras ?: return
                        @Suppress("DEPRECATION") // the type is checked in BikeData.of
                        feed.onData(BikeData.of { extras.get(it) }, SystemClock.elapsedRealtime())
                    }
                    DISCONNECTED -> feed.onDisconnected()
                }
                publish()
            }.onFailure { Log.w("WunderLinq", "broadcast", it) }
        }
    }

    private val check = object : Runnable {
        override fun run() { publish(); handler.postDelayed(this, CHECK_MS) }
    }

    fun start(context: Context) {
        stop()
        val app = context.applicationContext
        this.context = app
        feed = BikeFeed()
        val filter = IntentFilter(DATA).apply { addAction(DISCONNECTED) }
        // Exported: the WunderLINQ app sends it, without a permission
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        check.run()
    }

    fun stop() {
        handler.removeCallbacks(check)
        context?.let { runCatching { it.unregisterReceiver(receiver) } }
        context = null
        ObdHub.external(ObdState())
        FuelTrip.setBikeRange(null)
    }

    private fun publish() {
        if (context == null) return
        val d = feed.current(SystemClock.elapsedRealtime())
        ObdHub.external(
            if (d == null) ObdState(ObdLink.SEARCHING, readsFaults = false)
            else ObdState(ObdLink.CONNECTED, "WunderLINQ", d.rpm, d.coolantC, d.volts, readsFaults = false),
        )
        FuelTrip.setBikeRange(d?.rangeKm)
    }
}
