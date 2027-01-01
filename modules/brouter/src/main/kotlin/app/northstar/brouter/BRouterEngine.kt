package app.northstar.brouter

import app.northstar.core.GeoPoint
import btools.mapaccess.PhysicalFile
import btools.router.FormatJson
import btools.router.OsmNodeNamed
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * BRouter's routing engine without Android. [segments]: folder with the routing files; [work]: folder for the profiles
 * (BRouter reads them from files, next to its tag table `lookups.dat`); [memoryMb]: what the engine may use for its caches.
 */
internal class BRouterEngine(private val segments: File, private val work: File, private val lookups: ByteArray, private val memoryMb: Int) {
    class Failed(message: String) : IOException(message)

    @Volatile private var running: RoutingEngine? = null

    /** GeoJSON route, or [Failed] with BRouter's error text. [alternative] 1 = on other roads than the best one, which BRouter computes first. A new request ends the one before (the rider changed their mind). */
    fun route(from: GeoPoint, to: GeoPoint, profile: String, headingDeg: Int?, /** BRouter's closed places. */ nogos: String? = null, alternative: Int = 0, timeoutMs: Long = TIMEOUT_MS): String {
        running?.terminate()
        return synchronized(this) {
            // Without the folder (no file was ever loaded) BRouter complains about it instead of naming the file it needs
            segments.mkdirs()
            val context = RoutingContext().apply { memoryclass = memoryMb; localFunction = profileFile(profile).path; setAlternativeIdx(alternative) }
            val params = RoutingParamCollector()
            val points: List<OsmNodeNamed> = params.getWayPointList("${from.lon},${from.lat}|${to.lon},${to.lat}")
            // A real map: BRouter takes "nogos" out of it
            params.setParams(context, points, HashMap<String, String>().apply {
                put("timode", TURN_INSTRUCTION_MODE)
                headingDeg?.let { put("direction", it.mod(360).toString()) }
                nogos?.let { put("nogos", it) }
            })
            val engine = RoutingEngine(null, null, segments, points, context, RoutingEngine.BROUTER_ENGINEMODE_ROUTING)
            engine.quite = true
            running = engine
            try { engine.doRun(if (alternative > 0) minOf(timeoutMs, OTHER_TIMEOUT_MS) else timeoutMs) } finally { running = null }
            engine.errorMessage?.let { throw Failed(it) }
            FormatJson(context).format(engine.foundTrack ?: throw Failed("no track found"))
        }
    }

    /** Ends the running [route], which then fails. Any thread. */
    fun cancel() { running?.terminate() }

    /** Null = all checksums of the routing [file] are right, else what is wrong. */
    fun check(file: File): String? = try {
        val version = PhysicalFile.checkVersionIntegrity(file)
        val expected = LOOKUP_VERSION.find(lookups.decodeToString())?.groupValues?.get(1)?.toInt()
        if (version != expected) "made for another version of BRouter" else PhysicalFile.checkFileIntegrity(file)
    } catch (e: Exception) {
        e.message ?: e.javaClass.simpleName
    }

    /** The profile as a file named after its content: BRouter keeps the parsed profile as long as the file is the same. */
    private fun profileFile(text: String): File {
        val sha = MessageDigest.getInstance("SHA-256").digest(lookups + text.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        val dir = File(work, sha).apply { mkdirs() }
        store(File(dir, "lookups.dat"), lookups)
        return File(dir, "profile.brf").also { store(it, text.toByteArray()) }
    }

    private fun store(file: File, content: ByteArray) {
        if (file.length() == content.size.toLong()) return
        val part = File(file.path + ".part")
        part.writeBytes(content)
        if (!part.renameTo(file)) throw IOException("cannot write ${file.name}")
    }

    private companion object {
        /** Turn instructions in the "OsmAnd" style – the JSON voice hints use BRouter's plain command numbers then. */
        const val TURN_INSTRUCTION_MODE = "3"
        const val TIMEOUT_MS = 60_000L
        /** The rider already has a route: waiting longer for a second one is not worth it. */
        const val OTHER_TIMEOUT_MS = 30_000L
        val LOOKUP_VERSION = Regex("---lookupversion:(\\d+)")
    }
}
