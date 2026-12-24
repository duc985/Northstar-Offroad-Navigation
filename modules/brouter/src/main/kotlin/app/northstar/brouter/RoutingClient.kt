package app.northstar.brouter

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import app.northstar.core.GeoPoint
import app.northstar.core.route.BRouterFormat
import app.northstar.core.route.RoutingException
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Calls [RoutingService], bound per request. All functions block. */
internal object RoutingClient {
    /** BRouter's GeoJSON answer. [missing] is told when a routing file isn't there. */
    fun route(c: Context, from: GeoPoint, to: GeoPoint, profile: String, headingDeg: Double?, missing: (tile: String) -> Unit): String {
        val out = File.createTempFile("route", ".json", c.cacheDir)
        try {
            val heading = headingDeg?.takeIf { it.isFinite() }?.roundToInt()?.mod(360) ?: -1
            val error = call(c) { it.route(from.lat, from.lon, to.lat, to.lon, profile, heading, out.path) }
            if (error != null) {
                BRouterFormat.missingTile(error)?.let(missing)
                throw RoutingException(BRouterFormat.errorText(error))
            }
            return out.readText()
        } finally {
            out.delete()
        }
    }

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
            throw RoutingException("Offline routing stopped while computing – destination too far for this device?", e)
        } finally {
            runCatching { c.unbindService(connection) }
        }
    }

    private const val NO_ANSWER = "Offline routing does not answer – try again"
}
