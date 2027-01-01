package app.northstar.brouter

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import app.northstar.core.GeoPoint
import app.northstar.core.route.RoutingException
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Calls [RoutingService], bound per request. All functions block. */
internal object RoutingClient {
    /** BRouter's answer: [text] is GeoJSON, or [error] says in BRouter's words why there is none. */
    class Answer(val text: String, val error: String?)

    fun route(c: Context, from: GeoPoint, to: GeoPoint, profile: String, headingDeg: Double?, nogos: String?, alternative: Int = 0): Answer {
        val out = File.createTempFile("route", ".json", c.cacheDir)
        try {
            val heading = headingDeg?.takeIf { it.isFinite() }?.roundToInt()?.mod(360) ?: -1
            val error = call(c) {
                routing = it
                try { it.route(from.lat, from.lon, to.lat, to.lon, profile, heading, nogos.orEmpty(), alternative, out.path) } finally { routing = null }
            }
            return Answer(if (error == null) out.readText() else "", error)
        } finally {
            out.delete()
        }
    }

    /** The service while it computes a route. */
    @Volatile private var routing: IRoutingService? = null

    /** Ends the running [route] soon. */
    fun cancel() { runCatching { routing?.cancel() } }

    /** Null = the routing [file] is intact. */
    fun check(c: Context, file: File): String? = call(c) { it.check(file.path) }

    private fun call(c: Context, block: (IRoutingService) -> String?): String? {
        val latch = CountDownLatch(1)
        var service: IRoutingService? = null
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                service = IRoutingService.Stub.asInterface(binder); latch.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        try {
            if (!c.bindService(Intent(c, RoutingService::class.java), connection, Context.BIND_AUTO_CREATE)) throw RoutingException(NO_ANSWER)
            if (!latch.await(10, TimeUnit.SECONDS)) throw RoutingException(NO_ANSWER)
            return block(service ?: throw RoutingException(NO_ANSWER))
        } catch (e: android.os.RemoteException) {
            throw RoutingException("Offline routing stopped while computing – try again or use Online", e)
        } finally {
            runCatching { c.unbindService(connection) }
        }
    }

    private const val NO_ANSWER = "Offline routing does not answer – try again"
}
