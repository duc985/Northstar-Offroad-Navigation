package app.northstar.core.camera

/** Who made a camera: decides how Northstar talks to it. */
enum class CameraMaker(val label: String) {
    INSTA360("Insta360"), GOPRO("GoPro");

    companion object {
        /** By what a camera sends into the air; null = no camera Northstar can talk to. [goProService]: it announces GoPro's service FEA6. */
        fun of(name: String, goProService: Boolean): CameraMaker? = when {
            // Not by the name: a second device next to a GoPro Max called itself "GoPro Cam" and was none
            goProService -> GOPRO
            PairedCamera.looksLikeInsta360(name) -> INSTA360
            else -> null
        }
    }
}

/** A camera the rider has paired. [name] is what it calls itself: the end of it is needed to wake an Insta360. */
data class PairedCamera(
    val name: String,
    val address: String,
    /** The rider's own name for it. */
    val label: String,
    /** Started and stopped with the button of the remote. */
    val withRemote: Boolean = true,
    val battery: Int? = null,
    val maker: CameraMaker = CameraMaker.INSTA360,
) {
    companion object {
        const val MAX = 4
        const val MAX_LABEL = 24

        /** One line per camera, fields separated by tabs. The maker comes last and only if it is not Insta360: so older versions still read those. */
        fun store(cameras: List<PairedCamera>): String = cameras.joinToString("\n") {
            listOf(clean(it.name), it.address, clean(it.label), if (it.withRemote) "1" else "0", it.battery?.toString().orEmpty(), it.maker.name).dropLast(if (it.maker == CameraMaker.INSTA360) 1 else 0).joinToString("\t")
        }

        /** From the settings or a settings file (untrusted): lines that make no sense are left out. */
        fun parse(text: String?): List<PairedCamera> = text.orEmpty().take(4_000).lines().mapNotNull { line ->
            val f = line.split('\t')
            if (f.size !in 5..6 || !ADDRESS.matches(f[1])) return@mapNotNull null
            val maker = if (f.size == 5) CameraMaker.INSTA360 else CameraMaker.entries.find { it.name == f[5] } ?: return@mapNotNull null
            val name = clean(f[0]).ifEmpty { return@mapNotNull null }
            PairedCamera(name, f[1], clean(f[2]).take(MAX_LABEL).ifEmpty { labelFor(name) }, f[3] == "1", f[4].toIntOrNull()?.takeIf { it in 0..100 }, maker)
        }.distinctBy { it.address }.take(MAX)

        /** "Ace Pro 2 ABC123" → "Ace Pro 2": without the end of the serial number. */
        fun labelFor(name: String): String {
            val short = name.trim().substringBeforeLast(' ', "").trim()
            return clean(short.ifEmpty { name }).take(MAX_LABEL).trim()
        }

        /** Insta360 cameras by the names they send. */
        fun looksLikeInsta360(name: String): Boolean = NAMES.any { name.startsWith(it, ignoreCase = true) } || "insta360" in name.lowercase()

        private fun clean(s: String) = s.filter { !it.isISOControl() }.trim().take(60)
        private val ADDRESS = Regex("(?:[0-9A-F]{2}:){5}[0-9A-F]{2}")
        private val NAMES = listOf("X3 ", "X4 ", "X5 ", "X6 ", "Ace ", "ONE ", "GO ")
    }
}

/** Button of the handlebar remote that starts and stops the cameras. */
enum class CameraButton(val label: String) {
    A_TWICE("A twice"), B_HELD("B held"), OFF("Off");

    companion object {
        fun of(name: String?): CameraButton = entries.firstOrNull { it.name == name } ?: A_TWICE
    }
}

/** What one press of the remote's button does with the cameras chosen for it. */
enum class RemotePlan {
    START, STOP,
    /** They are being woken right now: an impatient second press must not call that off. */
    WAIT,
    NOTHING;

    companion object {
        fun of(phases: List<CameraPhase>): RemotePlan = when {
            phases.isEmpty() -> NOTHING
            phases.any { it.recording } -> STOP
            phases.any { it.onTheWay } -> WAIT
            else -> START
        }
    }
}

/**
 * The short message after a press of the remote's button: once every camera has started or stopped, or the first one failed.
 * [of] gives null as long as nothing is decided.
 */
object CameraNews {
    fun of(plan: RemotePlan, views: List<Pair<String, CameraPhase>>): String? {
        if (views.isEmpty() || views.any { (_, p) -> p.onTheWay || p == CameraPhase.STOPPING || p == CameraPhase.LOOKING }) return null
        val bad = views.firstOrNull { (_, p) -> p.problem || p == CameraPhase.UNKNOWN }
        if (bad != null) return "${bad.first}: " + when (bad.second) {
            CameraPhase.SILENT -> "restart the camera"
            CameraPhase.NOT_STARTED -> "not recording"
            CameraPhase.UNKNOWN -> "connection lost"
            else -> "not reachable"
        }
        val n = views.size
        val recording = views.count { it.second == CameraPhase.RECORDING }
        return when (plan) {
            RemotePlan.START -> if (recording == n) "${count(n)} recording" else null
            RemotePlan.STOP -> if (recording == 0) "${count(n)} stopped" else null
            else -> null
        }
    }

    private fun count(n: Int) = if (n == 1) "Camera" else "$n cameras"
}

/**
 * Android silently finds nothing any more after five searches within 30 s (all cameras and modules of the app together):
 * tells how long to wait before the next one. Any thread.
 */
class SearchBudget(private val max: Int = 4, private val windowMs: Long = 31_000) {
    private val starts = ArrayDeque<Long>()

    /** Books a search and returns when it may start, in ms from [now]. */
    @Synchronized
    fun waitMs(now: Long): Long {
        while (starts.isNotEmpty() && now - starts.first() >= windowMs) starts.removeFirst()
        val at = if (starts.size < max) now else maxOf(now, starts[starts.size - max] + windowMs)
        starts.addLast(at)
        return at - now
    }
}

/** "Keep camera ready" only while riding: from the first metres until five minutes after the last ones. */
class RidingGate(private val holdMs: Long = 5 * 60_000L) {
    private var movedAt: Long? = null

    fun onSpeed(speedMs: Double, nowMs: Long): Boolean {
        if (speedMs >= MOVING) movedAt = nowMs
        return riding(nowMs)
    }

    fun riding(nowMs: Long): Boolean = movedAt?.let { nowMs - it < holdMs } == true

    private companion object { const val MOVING = 2.5 }
}

/** The recording time on a tile: 0:07, 12:34, 1:02:03. */
fun recordingTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60)
}
