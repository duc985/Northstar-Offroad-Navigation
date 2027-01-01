package app.northstar.core.camera

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The way to one camera: Bluetooth in the app, an imitated camera in the tests. */
interface CameraLink {
    /** Pieces from the camera in the order they came. */
    val incoming: LinkedBlockingQueue<ByteArray>
    val up: Boolean
    /** Sends one frame; false = Bluetooth refused it. */
    fun write(frame: ByteArray): Boolean
}

data class CameraState(
    /** null = the camera has not said. */
    val status: CaptureStatus? = null,
    val battery: Int? = null,
    val lastFile: String? = null,
    /** What the rider has to do now, e.g. confirm on the camera. */
    val prompt: String? = null,
)

data class Step(val name: String, val ok: Boolean, val detail: String)

/**
 * Talks to one camera over a [CameraLink]: handshake, start, stop, status, battery and the guided test. All functions
 * block and belong to one thread; [cancel] may come from any. Everything sent and received goes to [log].
 */
class CameraSession(
    private val link: CameraLink,
    /** What the camera remembers this device by. */
    private val authId: String,
    private val log: (String) -> Unit,
    private val onState: (CameraState) -> Unit = {},
    /** Shorter waits in the tests. */
    private val timeScale: Double = 1.0,
) : CameraTalk {
    var state = CameraState()
        private set(value) { if (value != field) { field = value; onState(value) } }

    override val status: CaptureStatus? get() = state.status

    private val reader = CameraFrameReader()
    private val answers = HashMap<Int, CameraFrame.Message>()
    private var seq = 0
    private var synced = false
    private var authorized = false
    private var lastKeepAlive = System.nanoTime()
    @Volatile private var cancelled = false

    override fun cancel() { cancelled = true }

    /** Ready again after a [cancel] that came too late. */
    override fun resume() { cancelled = false }

    /**
     * True when the camera answers questions. If it stays silent it is asked for permission, unless [mayAsk] is false: a
     * camera in use by the Insta360 app lets others connect but answers nothing, and asking only costs a minute.
     */
    override fun handshake(mayAsk: Boolean): Boolean {
        send("SYNC", CameraProtocol.sync())
        waitUntil(2_000) { synced }
        log(if (synced) "sync answered" else "no answer to sync")
        if (queryStatus() != null) { log("camera answers without authorization"); return true }
        return mayAsk && authorize()
    }

    /** Asks the camera for permission; the first time its owner has to confirm on its screen. */
    fun authorize(): Boolean {
        val check = request(CameraProtocol.CHECK_AUTHORIZATION, CameraProtocol.checkAuthorizationBody(authId), 5_000)
        log("authorization check: " + (check?.let { "field 1 = ${CameraProtocol.firstNumber(it.body)}" } ?: "no answer"))
        // The meaning of the numbers is only known second-hand (1 = yes, 2 = ask), so an answered question decides
        val known = check != null && CameraProtocol.firstNumber(check.body) == 1L
        if (known || check == null || CameraProtocol.firstNumber(check.body) != 2L) {
            if (queryStatus() != null) { authorized = true; return true }
        }
        state = state.copy(prompt = "Look at the camera: confirm the connection on its screen")
        try {
            request(CameraProtocol.REQUEST_AUTHORIZATION, CameraProtocol.requestAuthorizationBody(), 5_000)
            val end = deadline(45_000)
            while (alive() && System.nanoTime() < end) {
                if (queryStatus() != null) { authorized = true; log("camera answers after authorization"); return true }
                pump(1_000)
            }
        } finally {
            state = state.copy(prompt = null)
        }
        log("camera still silent")
        return false
    }

    override fun queryStatus(): CaptureStatus? {
        val m = request(CameraProtocol.GET_CAPTURE_STATUS, timeoutMs = 3_000)?.takeIf { it.code == CameraProtocol.OK } ?: return null
        return CameraProtocol.captureStatus(m.body)?.also { state = state.copy(status = it) }
    }

    override fun queryBattery(): Int? {
        val m = request(CameraProtocol.GET_OPTIONS, CameraProtocol.batteryBody(), 3_000)?.takeIf { it.code == CameraProtocol.OK }
        val percent = m?.let { CameraProtocol.batteryPercent(it.body) }
        state = state.copy(battery = percent)
        return percent
    }

    override fun start(): Step = capture("Start", CameraProtocol.START_CAPTURE, wanted = true)

    override fun stop(): Step = capture("Stop", CameraProtocol.STOP_CAPTURE, wanted = false)

    /** Sends the command and waits until the camera itself reports the change – an "OK" alone proves nothing. */
    private fun capture(name: String, code: Int, wanted: Boolean): Step {
        var answer = request(code, timeoutMs = 8_000)
        if (answer?.code != CameraProtocol.OK && !authorized && alive() && queryStatus()?.recording != wanted) {
            log("$name refused or unanswered, trying with authorization")
            if (authorize()) answer = request(code, timeoutMs = 8_000)
        }
        val said = when (answer?.code) {
            null -> "no answer"
            CameraProtocol.OK -> "camera said OK"
            else -> "camera said ${answer.code}"
        }
        val file = answer?.let { CameraProtocol.recordedFile(it.body) }
        if (file != null) state = state.copy(lastFile = file)
        val done = waitForRecording(wanted, 8_000)
        val now = when (state.status?.recording) { null -> "status unknown"; true -> "it is recording"; false -> "it is idle" }
        return Step(name, done, listOfNotNull(said, now, file).joinToString(", "))
    }

    private fun waitForRecording(wanted: Boolean, ms: Long): Boolean {
        val end = deadline(ms)
        while (alive()) {
            // Asked anew each time: a status from before the command must not count
            if (queryStatus()?.recording == wanted) return true
            if (System.nanoTime() >= end) return false
            waitUntil(1_000) { state.status?.recording == wanted }
        }
        return false
    }

    /**
     * The guided test: everything Northstar would need, in one go. [onStep] after each step. A recording it started is
     * stopped again even if the test is cancelled.
     */
    fun runTest(recordMs: Long = 10_000, manualMs: Long = 30_000, onStep: (Step) -> Unit): List<Step> {
        val steps = mutableListOf<Step>()
        fun add(s: Step): Boolean { steps += s; log("TEST ${if (s.ok) "PASS" else "FAIL"} ${s.name}: ${s.detail}"); onStep(s); return s.ok }
        cancelled = false
        var ours = false
        try {
            val before = queryStatus()
            if (!add(Step("Read status", before != null, before?.let { if (it.recording) "recording (${it.state})" else "idle" } ?: "no answer"))) return steps
            val battery = queryBattery()
            add(Step("Read battery", battery != null, battery?.let { "$it %" } ?: "not reported"))
            if (before!!.recording) { add(Step("Start", false, "the camera is already recording – stop it and run the test again")); return steps }
            ours = true
            val started = add(start())
            if (started) {
                state = state.copy(prompt = "Recording – check the red light on the camera")
                val end = deadline(recordMs)
                while (alive() && System.nanoTime() < end) { pump(1_000); queryStatus() }
                add(Step("Keeps recording", state.status?.recording == true, "${state.status?.seconds ?: "?"} s on the camera's clock"))
            }
            state = state.copy(prompt = null)
            if (!alive()) return steps
            val stopped = add(stop())
            if (stopped) ours = false
            if (!started || !stopped) return steps
            state = state.copy(prompt = "Now press the record button on the camera itself")
            val seen = waitForRecording(true, manualMs)
            add(Step("Notices a start on the camera", seen, if (seen) "seen" else "nothing seen"))
            if (seen) {
                state = state.copy(prompt = "Now stop the recording on the camera")
                val end = waitForRecording(false, manualMs)
                add(Step("Notices a stop on the camera", end, if (end) "seen" else "nothing seen"))
            }
        } finally {
            if (cancelled) log("test cancelled")
            if (!link.up) add(Step("Connection", false, "lost during the test"))
            cancelled = false
            if (ours && link.up) { log("stopping the test recording"); stop() }
            state = state.copy(prompt = null)
        }
        return steps
    }

    /**
     * After waking a camera: records for [recordMs] and stops again, with the time since the rider's tap ([sinceTapMs]) in the
     * steps. A recording that is already running is left alone.
     */
    fun recordOnce(recordMs: Long = 10_000, sinceTapMs: () -> Long, onStep: (Step) -> Unit) {
        fun add(s: Step) { log("TEST ${if (s.ok) "PASS" else "FAIL"} ${s.name}: ${s.detail}"); onStep(s) }
        if (queryStatus()?.recording == true) { add(Step("Start", false, "the camera is already recording, left alone")); return }
        try {
            val s = start()
            add(s.copy(detail = "${s.detail}, ${seconds(sinceTapMs())} after the tap"))
            if (s.ok) pump(recordMs)
        } finally {
            // Also when cancelled: nothing this test started may go on recording
            cancelled = false
            if (link.up) add(stop()) else add(Step("Connection", false, "lost during the recording"))
        }
    }

    /** Works off what comes in for [ms] and keeps the connection alive. */
    override fun pump(ms: Long) { waitUntil(ms) { false } }

    // ---- frames ----

    private fun request(code: Int, body: ByteArray = ByteArray(0), timeoutMs: Long): CameraFrame.Message? {
        seq = seq % 254 + 1 // the cameras' own apps stay in one byte
        val n = seq
        answers.remove(n)
        if (!send("${CameraProtocol.codeName(code)} #$n", CameraProtocol.message(code, n, body))) return null
        waitUntil(timeoutMs) { n in answers }
        val a = answers.remove(n)
        if (a == null) log("no answer to ${CameraProtocol.codeName(code)} #$n")
        return a
    }

    private fun send(what: String, frame: ByteArray): Boolean {
        log("> $what  ${CameraProtocol.hex(frame)}")
        return link.write(frame).also { if (!it) log("Bluetooth refused to send $what") }
    }

    /** The link is still there. */
    override val connected: Boolean get() = link.up

    private fun alive() = link.up && !cancelled

    private fun deadline(ms: Long) = System.nanoTime() + (ms * timeScale * 1_000_000).toLong()

    private fun waitUntil(ms: Long, done: () -> Boolean): Boolean {
        val end = deadline(ms)
        while (alive()) {
            if (done()) return true
            val left = end - System.nanoTime()
            if (left <= 0) return false
            val piece = link.incoming.poll(left.coerceAtMost(200_000_000), TimeUnit.NANOSECONDS)
            if (piece != null) reader.feed(piece).forEach(::received)
            if (System.nanoTime() - lastKeepAlive > KEEP_ALIVE_NS) {
                lastKeepAlive = System.nanoTime()
                link.write(CameraProtocol.keepAlive()) // not logged: every two seconds
            }
        }
        return done()
    }

    private fun received(f: CameraFrame) {
        when (f) {
            CameraFrame.KeepAlive -> {}
            CameraFrame.Sync -> { synced = true; log("< SYNC") }
            is CameraFrame.Unknown -> log("< ?  ${CameraProtocol.hex(f.raw)}")
            is CameraFrame.Message -> {
                log("< ${CameraProtocol.codeName(f.code)} #${f.seq}  ${CameraProtocol.hex(f.body)}")
                when {
                    f.code == CameraProtocol.NOTIFY_CAPTURE_STATUS ->
                        CameraProtocol.captureStatus(f.body)?.let { state = state.copy(status = it) }
                    f.code >= CameraProtocol.NOTIFICATIONS -> {}
                    else -> { if (answers.size > 50) answers.clear(); answers[f.seq] = f }
                }
            }
        }
    }

    companion object {
        private const val KEEP_ALIVE_NS = 2_000_000_000L
        fun seconds(ms: Long): String = "%.1f s".format(java.util.Locale.ROOT, ms / 1000.0)
    }
}
