package app.northstar.brouter

import android.app.ActivityManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import app.northstar.core.GeoPoint
import app.northstar.core.route.BRouterFormat
import java.io.File

/** Runs [BRouterEngine] in the process ":routing" (see the manifest). */
class RoutingService : Service() {
    private val engine by lazy {
        val memory = getSystemService(ActivityManager::class.java).largeMemoryClass / 2
        BRouterEngine(
            segments = SegmentStore.dir(this), work = File(cacheDir, "routing"),
            lookups = assets.open("brouter/lookups.dat").use { it.readBytes() }, memoryMb = memory.coerceIn(32, 128),
        )
    }

    private val binder = object : IRoutingService.Stub() {
        override fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, profile: String, headingDeg: Int, nogos: String, alternative: Int, answerFile: String): String? =
            guarded {
                val answer = engine.route(GeoPoint(fromLat, fromLon), GeoPoint(toLat, toLon), profile, headingDeg.takeIf { it >= 0 }, nogos.takeIf { it.isNotEmpty() }, alternative)
                File(answerFile).writeText(answer)
                null
            }

        override fun cancel() = engine.cancel()

        override fun check(file: String): String? = guarded { engine.check(File(file)) }
    }

    /** Nothing may escape: an exception would end the process, and the rider would only read "stopped". */
    private fun guarded(block: () -> String?): String? = try {
        block()
    } catch (e: BRouterEngine.Failed) {
        e.message
    } catch (e: OutOfMemoryError) {
        BRouterFormat.MEMORY_LIMIT
    } catch (e: Throwable) {
        Log.w("Routing", "engine", e)
        e.message ?: e.javaClass.simpleName
    }

    override fun onBind(intent: Intent?): IBinder = binder
}
