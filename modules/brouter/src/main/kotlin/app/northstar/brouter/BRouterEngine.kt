package app.northstar.brouter

import app.northstar.core.GeoPoint
import app.northstar.core.route.TurnRound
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

    /** How many routes the last one helped with, for the tests: the result doesn't tell. */
    internal var helped = 0
        private set

    /**
     * GeoJSON route, or [Failed] with BRouter's error text. [headingDeg]: the rider's course, turning round costs about 500 m.
     * [alternative] 1 = on other roads than the best one, which BRouter computes first. A new request ends the one before
     * (the rider changed their mind). Close to the last route to the same place BRouter searches with its help: the same result, sooner.
     */
    fun route(from: GeoPoint, to: GeoPoint, profile: String, headingDeg: Int?, /** BRouter's closed places. */ nogos: String? = null, alternative: Int = 0, timeoutMs: Long = TIMEOUT_MS): String {
        running?.terminate()
        return synchronized(this) {
            // Without the folder (no file was ever loaded) BRouter complains about it instead of naming the file it needs
            segments.mkdirs()
            val profileFile = profileFile(profile)
            val last = LastRoute(work, profileFile.parentFile!!.name, segments)
            fun run() = Run(from, to, profileFile, headingDeg, nogos, alternative)
            var run = run()
            if (alternative == 0 && run.useLast(last, from)) {
                run.start(minOf(timeoutMs, AGAIN_TIMEOUT_MS))
                if (run.engine.isTerminated) throw Failed(run.engine.errorMessage ?: "cancelled")
                if (run.engine.errorMessage == null && run.engine.foundTrack != null) {
                    helped++
                    return@synchronized run.answer(last).let { ahead(it, run, from, to, profileFile, headingDeg, nogos, timeoutMs) }
                }
                // Whatever is wrong with the last route: it goes without
                last.forget()
                run = run()
            }
            run.start(if (alternative > 0) minOf(timeoutMs, OTHER_TIMEOUT_MS) else timeoutMs)
            val best = run.answer(last.takeIf { alternative == 0 })
            if (alternative == 0) ahead(best, run, from, to, profileFile, headingDeg, nogos, timeoutMs) else best
        }
    }

    /** [best], the answer of [run], or the way ahead if [best] begins with turning round and the other one is hardly longer ([TurnRound]). */
    private fun ahead(best: String, run: Run, from: GeoPoint, to: GeoPoint, profile: File, headingDeg: Int?, nogos: String?, timeoutMs: Long): String {
        val line = headingDeg?.let { TurnRound.line(run.engine.foundTrack.line, it.toDouble()) } ?: return best
        val other = Run(from, to, profile, headingDeg, nogos, 0, line)
        // Not kept as the last route: the next request has another line, or none
        other.useHelpOf(run)
        other.start(minOf(timeoutMs, AGAIN_TIMEOUT_MS))
        if (other.engine.isTerminated) throw Failed(other.engine.errorMessage ?: "cancelled")
        // A routing file missing ahead, out of time: turning round is right
        val way = other.engine.foundTrack?.takeIf { other.engine.errorMessage == null }?.line ?: return best
        return if (TurnRound.begins(way, headingDeg.toDouble()) || TurnRound.opens(way, nogos)) best else other.answer(null)
    }

    /** One computation: BRouter's objects can't be used twice. To be started in any case, it holds the parsed profile until then. */
    private inner class Run(from: GeoPoint, to: GeoPoint, profile: File, headingDeg: Int?, nogos: String?, alternative: Int, /** Costs extra to cross. */ line: String? = null) {
        private val context = RoutingContext().apply { memoryclass = memoryMb; localFunction = profile.path; setAlternativeIdx(alternative) }
        private val points: List<OsmNodeNamed>
        val engine: RoutingEngine

        init {
            val params = RoutingParamCollector()
            points = params.getWayPointList("${from.lon},${from.lat}|${to.lon},${to.lat}")
            // A real map: BRouter takes "nogos" out of it
            params.setParams(context, points, HashMap<String, String>().apply {
                put("timode", TURN_INSTRUCTION_MODE)
                // Not "direction": BRouter only looks at that one while it goes on with the last route
                headingDeg?.let { put("heading", it.mod(360).toString()) }
                nogos?.let { put("nogos", it) }
                line?.let { put("polylines", it) }
            })
            engine = RoutingEngine(null, null, segments, points, context, RoutingEngine.BROUTER_ENGINEMODE_ROUTING)
            engine.quite = true
        }

        /** False = [last] doesn't fit this request. */
        fun useLast(last: LastRoute, from: GeoPoint): Boolean {
            context.rawTrackPath = last.usable(points.last(), context, from)?.path
            return context.rawTrackPath != null
        }

        /** The route of [run], the same request without the line behind the rider, limits this search. */
        fun useHelpOf(run: Run) {
            val file = File(work, "round.tmp")
            val raw = run.engine.foundRawTrack ?: return
            if (LastRoute.write(raw, file, context.nogoChecksums)) context.rawTrackPath = file.path
        }

        fun start(timeoutMs: Long) {
            running = engine
            try { engine.doRun(timeoutMs) } finally { running = null }
        }

        fun answer(keep: LastRoute?): String {
            engine.errorMessage?.let { throw Failed(it) }
            val track = engine.foundTrack ?: throw Failed("no track found")
            // None when the last one is still good
            engine.foundRawTrack?.let { keep?.store(it) }
            return FormatJson(context).format(track)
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
        /** With the help of the last route: if that takes longer, a search without it. */
        const val AGAIN_TIMEOUT_MS = 10_000L
        val LOOKUP_VERSION = Regex("---lookupversion:(\\d+)")
    }
}
