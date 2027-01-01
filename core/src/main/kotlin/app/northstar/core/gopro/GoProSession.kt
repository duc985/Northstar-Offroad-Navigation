package app.northstar.core.gopro

import app.northstar.core.camera.Step
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class GoProPacket(val channel: GoProChannel, val bytes: ByteArray)

/** The way to one GoPro: Bluetooth in the app, [DemoGoPro] in the tests. */
interface GoProLink {
    /** Packets from the camera in the order they came. */
    val incoming: LinkedBlockingQueue<GoProPacket>
    val up: Boolean
    /** Sends one packet of at most 20 bytes; false = Bluetooth refused it. */
    fun write(channel: GoProChannel, packet: ByteArray): Boolean
}

data class GoProState(
    val info: GoProInfo? = null,
    /** Only what the camera has said. */
    val values: Map<GoProStatus, Long> = emptyMap(),
    /** What the tester has to do now. */
    val prompt: String? = null,
    /** False = the camera refuses the signal that shall keep it awake (seen with a GoPro Max); null = no answer yet. */
    val keepAliveOk: Boolean? = null,
    /** Start of the running recording ([System.nanoTime]); null = not recording. */
    val beganNs: Long? = null,
) {
    val recording: Boolean? get() = values[GoProStatus.RECORDING]?.let { it != 0L }
    val battery: Int? get() = values[GoProStatus.BATTERY]?.toInt()?.takeIf { it in 0..100 }
    val seconds: Long? get() = values[GoProStatus.SECONDS]
    val isVideo: Boolean? get() = values[GoProStatus.GROUP]?.let { it != GoProProtocol.GROUP_PHOTO && it != GoProProtocol.GROUP_TIMELAPSE }
    /** Busy or still starting; unknown counts as free. */
    val busy: Boolean get() = values[GoProStatus.BUSY] == 1L || values[GoProStatus.READY] == 0L
    /** After waking up the camera still has to read its card; until then it refuses to record (GoPro Max: "unknown", then "busy", then OK). */
    val cardStarting: Boolean get() = values[GoProStatus.CARD].let { it == 0xFFL || it == 4L }
    /** Null = nothing wrong with the memory card, or not said. */
    val cardProblem: String? get() = when (values[GoProStatus.CARD]) {
        null, 0L, 0xFFL -> null // the last one is GoPro's "unknown"
        1L -> "memory card full"
        2L -> "no memory card"
        3L -> "memory card must be formatted"
        4L -> "memory card busy"
        8L -> "memory card swapped"
        else -> "memory card: unknown state ${values[GoProStatus.CARD]}"
    }
    /** Full, missing or not formatted: a start makes no sense. */
    val cardUnusable: Boolean get() = (values[GoProStatus.CARD] ?: 0L) in 1L..3L
    val warnings: List<String> get() = listOfNotNull(
        cardProblem,
        "camera is overheating".takeIf { values[GoProStatus.OVERHEATING] == 1L },
        "camera is getting too cold".takeIf { values[GoProStatus.COLD] == 1L },
    )
}

/**
 * Talks to one GoPro over a [GoProLink]: hello, start, stop, status and the guided test. All functions block and belong to
 * one thread; [cancel] and [keepAwake] may be used from any. Everything sent and received goes to [log].
 */
class GoProSession(
    private val link: GoProLink,
    private val log: (String) -> Unit,
    private val onState: (GoProState) -> Unit = {},
    /** Shorter waits in the tests. */
    private val timeScale: Double = 1.0,
) {
    var state = GoProState()
        private set(value) { if (value != field) { field = value; onState(value) } }

    /** Off only to find out how long the camera stays awake without it. */
    @Volatile var keepAwake = true

    private val assemblers = GoProChannel.entries.associateWith { GoProAssembler() }
    private val answers = HashMap<Pair<GoProChannel, Int>, GoProAnswer>()
    private var lastKeepAlive = 0L
    /** The request waiting for its answer. */
    private var pending: Pair<GoProChannel, Int>? = null
    /** The camera reports changes by itself. */
    var registered = false
        private set
    @Volatile private var cancelled = false

    fun cancel() { cancelled = true }

    /** Ready again after a [cancel] that came too late. */
    fun resume() { cancelled = false }

    /** True when the camera answers. One that was asleep needs its time to start, so the question is repeated: often, because the time is measured. */
    fun hello(waitMs: Long = 30_000): Boolean {
        var finished = finishPairing(1_000)
        val end = deadline(waitMs)
        while (alive()) {
            val a = request(GoProChannel.COMMAND, GoProProtocol.hardwareInfo(), 1_000)
            if (a?.ok == true) {
                val info = GoProProtocol.info(a.body)
                log(info?.let { "camera: ${it.model}, model ${it.modelNumber}, firmware ${it.firmware}" } ?: "hardware info cannot be read")
                state = state.copy(info = info)
                break
            }
            if (System.nanoTime() >= end) { log("camera connected but silent"); return false }
            pump(200)
        }
        if (!alive()) return false
        if (!finished) finished = finishPairing(3_000)
        if (!finished) log("the camera did not confirm the end of pairing")
        readStatus(register = true)
        // While recording it says "busy" all the time (seen with a GoPro Max): no reason to wait, somebody may want to stop it
        if (!waitUntil(15_000) { !state.busy || state.recording == true }) log("the camera still says it is busy")
        return alive()
    }

    private fun finishPairing(timeoutMs: Long) = request(GoProChannel.NETWORK, GoProProtocol.pairingFinished("Northstar"), timeoutMs)?.ok == true

    /** Asks for everything; [register] = the camera shall also report changes. False = no answer. */
    fun readStatus(register: Boolean = false): Boolean {
        val all = GoProStatus.entries
        val a = request(GoProChannel.QUERY, if (register) GoProProtocol.registerStatus(all) else GoProProtocol.getStatus(all), 3_000)
        if (a != null) take(a.body)
        if (a?.ok == true) { if (register) registered = true; return true }
        // A camera that doesn't know one of them may refuse the whole question
        log("asking for each status alone")
        var any = false
        for (s in all) {
            if (!alive()) break
            val one = request(GoProChannel.QUERY, if (register) GoProProtocol.registerStatus(listOf(s)) else GoProProtocol.getStatus(listOf(s)), 1_500)
            if (one == null) { if (!any) return false else continue }
            take(one.body)
            any = true
            if (register && s == GoProStatus.RECORDING) registered = one.ok
        }
        return any
    }

    /** Asked now, not remembered; null = no answer. */
    fun recordingNow(): Boolean? {
        val a = request(GoProChannel.QUERY, GoProProtocol.getStatus(listOf(GoProStatus.RECORDING, GoProStatus.SECONDS)), 2_000) ?: return null
        val v = GoProProtocol.statusValues(a.body)
        take(a.body)
        return v[GoProStatus.RECORDING]?.let { it != 0L }
    }

    fun start(): Step = capture(true)
    fun stop(): Step = capture(false)

    /** Sends the command and waits until the camera itself reports the change: an "OK" alone proves nothing. */
    private fun capture(on: Boolean): Step {
        val name = if (on) "Start" else "Stop"
        val from = System.nanoTime()
        // Stop must always get through at once
        val waited = if (on) awaitReady(8_000) else 0
        var a = request(GoProChannel.COMMAND, GoProProtocol.shutter(on), 5_000)
        var refused = 0
        while (a != null && !a.ok && refused < 3 && alive()) {
            refused++
            log("$name refused (${a.status}), trying again")
            pump(500)
            if (on) awaitReady(3_000)
            a = request(GoProChannel.COMMAND, GoProProtocol.shutter(on), 5_000)
        }
        var claimed = false
        if (a != null && !a.ok && alive()) {
            log("$name still refused, trying as the app in control")
            claimed = request(GoProChannel.COMMAND, GoProProtocol.control(true), 3_000)?.ok == true
            if (claimed) { pump(500); a = request(GoProChannel.COMMAND, GoProProtocol.shutter(on), 5_000) }
        }
        val done = waitForRecording(on, 8_000)
        val took = seconds((System.nanoTime() - from) / 1_000_000)
        if (claimed) request(GoProChannel.COMMAND, GoProProtocol.control(false), 3_000)
        val said = when { a == null -> "no answer"; a.ok -> "camera said OK"; else -> "camera refused (${a.status})" }
        val now = when (state.recording) { null -> "status unknown"; true -> "it is recording"; false -> "it is idle" }
        return Step(name, done, listOfNotNull(said, now, if (done) "after $took" else null, "waited ${seconds(waited)} for the memory card".takeIf { waited >= 100 }, "refused $refused times first".takeIf { refused > 0 && a?.ok == true }, "only after taking control".takeIf { claimed && done }, state.cardProblem.takeIf { !done && on }).joinToString(", "))
    }

    /** Waits until the camera is not busy and has read its card; returns how long that took in ms. */
    private fun awaitReady(ms: Long): Long {
        val from = System.nanoTime()
        val end = deadline(ms)
        fun ready() = !state.busy && !state.cardStarting
        while (alive() && !ready()) {
            if (System.nanoTime() >= end) { log("not ready, trying anyway"); break }
            if (!waitUntil(500) { ready() } && !registered) readStatus()
        }
        return (System.nanoTime() - from) / 1_000_000
    }

    /** Lets the recording run and asks for its time every second, so that the tester sees it counting. */
    private fun watch(ms: Long) {
        val end = deadline(ms)
        while (alive() && System.nanoTime() < end) { pump(1_000); recordingNow() }
    }

    private fun waitForRecording(wanted: Boolean, ms: Long): Boolean {
        val end = deadline(ms)
        while (alive()) {
            if (recordingNow() == wanted) return true
            if (System.nanoTime() >= end) return false
            waitUntil(500) { state.recording == wanted }
        }
        return false
    }

    fun videoMode(): Step {
        val a = request(GoProChannel.COMMAND, GoProProtocol.videoMode(), 5_000)
        // The page may change a moment after the answer
        val end = deadline(5_000)
        while (alive() && state.isVideo != true && System.nanoTime() < end) { pump(500); readStatus() }
        return Step("Video mode", state.isVideo == true, when { a == null -> "no answer"; a.ok -> "camera said OK"; else -> "camera refused (${a.status})" })
    }

    /** The camera stays reachable for hours; a new connection wakes it. */
    fun sleep(): Step {
        val a = request(GoProChannel.COMMAND, GoProProtocol.sleep(), 3_000)
        return Step("Sleep", a?.ok == true || !link.up, when { a == null -> if (link.up) "no answer" else "connection closed by the camera"; a.ok -> "camera said OK"; else -> "camera refused (${a.status})" })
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
            val read = readStatus() && state.recording != null
            if (!add(Step("Read status", read, if (!read) "no answer" else if (state.recording == true) "recording" else "idle"))) return steps
            add(Step("Read battery", state.battery != null, state.battery?.let { "$it %" } ?: "not reported"))
            if (state.recording == true) { add(Step("Start", false, "the camera is already recording: stop it and run the test again")); return steps }
            awaitReady(8_000)
            state.cardProblem?.let { add(Step("Memory card", false, it)) }
            if (state.cardUnusable) return steps
            if (state.isVideo == false && !add(videoMode())) return steps
            ours = true
            val started = add(start())
            if (started) {
                state = state.copy(prompt = "Recording: check the red light on the camera")
                watch(recordMs)
                val still = recordingNow() == true
                add(Step("Keeps recording", still, "${state.seconds ?: "?"} s on the camera's clock"))
            }
            state = state.copy(prompt = null)
            if (!alive()) return steps
            val stopped = add(stop())
            if (stopped) ours = false
            if (!started || !stopped) return steps
            // Only what the camera reports by itself counts here, nothing is asked
            state = state.copy(prompt = "Now press the record button on the camera itself")
            val seen = waitUntil(manualMs) { state.recording == true }
            if (!alive()) return steps
            add(Step("Notices a start on the camera", seen, if (seen) "reported by the camera" else "nothing reported"))
            if (seen) {
                state = state.copy(prompt = "Now stop the recording on the camera")
                val end = waitUntil(manualMs) { state.recording == false }
                if (!alive()) return steps
                add(Step("Notices a stop on the camera", end, if (end) "reported by the camera" else "nothing reported"))
            }
        } finally {
            val wasCancelled = cancelled
            cancelled = false
            if (!link.up) add(Step("Connection", false, "lost during the test"))
            else if (ours) { log("stopping the test recording"); add(stop()) }
            if (wasCancelled) add(Step("Test", false, "cancelled"))
            state = state.copy(prompt = null)
        }
        return steps
    }

    /**
     * After a new connection: records for [recordMs] and stops again, with the time since the tester's tap ([sinceTapMs]) in
     * the steps. A recording that is already running is left alone.
     */
    fun recordOnce(recordMs: Long = 10_000, sinceTapMs: () -> Long, onStep: (Step) -> Unit) {
        fun add(s: Step) { log("TEST ${if (s.ok) "PASS" else "FAIL"} ${s.name}: ${s.detail}"); onStep(s) }
        cancelled = false
        when (recordingNow()) {
            null -> { add(Step("Start", false, "the camera does not say whether it is recording")); return }
            true -> { add(Step("Start", false, "the camera is already recording, left alone")); return }
            false -> {}
        }
        if (state.isVideo == false) videoMode().let { add(it); if (!it.ok) return }
        try {
            val s = start()
            add(s.copy(detail = "${s.detail}, ${seconds(sinceTapMs())} after the tap"))
            if (s.ok) watch(recordMs)
        } finally {
            // Also when cancelled: nothing this test started may go on recording
            cancelled = false
            if (link.up) add(stop()) else add(Step("Connection", false, "lost during the recording"))
        }
    }

    /** Works off what comes in for [ms] and keeps the camera awake. */
    fun pump(ms: Long) { waitUntil(ms) { false } }

    // ---- messages ----

    private fun request(channel: GoProChannel, message: ByteArray, timeoutMs: Long): GoProAnswer? {
        val key = channel to GoProProtocol.answerKey(channel, message)
        val name = GoProProtocol.name(channel, key.second)
        answers.remove(key)
        pending = key
        log("> $name  ${GoProProtocol.hex(message)}")
        if (!send(channel, message)) { log("Bluetooth refused to send $name"); return null }
        waitUntil(timeoutMs) { key in answers }
        return answers.remove(key).also { if (it == null) log("no answer to $name") }
    }

    private fun send(channel: GoProChannel, message: ByteArray) = GoProProtocol.packets(message).all { link.write(channel, it) }

    private fun alive() = link.up && !cancelled

    private fun deadline(ms: Long) = System.nanoTime() + (ms * timeScale * 1_000_000).toLong()

    private fun waitUntil(ms: Long, done: () -> Boolean): Boolean {
        val end = deadline(ms)
        while (alive()) {
            if (done()) return true
            val left = end - System.nanoTime()
            if (left <= 0) return false
            link.incoming.poll(left.coerceAtMost(200_000_000), TimeUnit.NANOSECONDS)?.let(::received)
            if (keepAwake && System.nanoTime() - lastKeepAlive > KEEP_ALIVE_NS) {
                lastKeepAlive = System.nanoTime()
                send(GoProChannel.SETTING, GoProProtocol.keepAlive()) // not logged: every three seconds
            }
        }
        return done()
    }

    private fun received(p: GoProPacket) {
        val m = assemblers.getValue(p.channel).feed(p.bytes) ?: return
        val key = GoProProtocol.keyOf(p.channel, m) ?: return
        val a = GoProProtocol.answer(p.channel, m)
        if (p.channel == GoProChannel.SETTING && key == GoProProtocol.KEEP_ALIVE) {
            if (a != null && a.ok != state.keepAliveOk) { state = state.copy(keepAliveOk = a.ok); log("< KEEP ALIVE  ${GoProProtocol.hex(m)} (further ones only if this changes)") }
            return
        }
        // Holds the serial number and the camera's WiFi name: not for the report
        val shown = if (p.channel == GoProChannel.COMMAND && key == GoProProtocol.HARDWARE_INFO) "${m.size} bytes, left out: serial number" else GoProProtocol.hex(m)
        log("< ${GoProProtocol.name(p.channel, key)}  $shown")
        val waiting = pending
        val unsupported = GoProProtocol.unsupported(p.channel, m)
        if (unsupported != null && waiting != null && waiting.first == p.channel && waiting.second shr 8 == key shr 8) { answers[waiting] = unsupported; return }
        if (a == null) return
        if (p.channel == GoProChannel.QUERY && key == GoProProtocol.STATUS_CHANGED) take(a.body)
        else { if (answers.size > 50) answers.clear(); answers[p.channel to key] = a }
    }

    private fun take(body: ByteArray) {
        val news = GoProProtocol.statusValues(body)
        val now = System.nanoTime()
        val recording = news[GoProStatus.RECORDING]?.let { it != 0L } ?: state.recording
        val seconds = news[GoProStatus.SECONDS] ?: 0
        // A start is reported without the time: the old value is still that of the recording before
        val began = when {
            recording != true -> null
            seconds > 0 -> now - seconds * 1_000_000_000
            else -> state.beganNs ?: now
        }
        state = state.copy(values = state.values + news, beganNs = began)
    }

    companion object {
        /** "Best practice" according to GoPro. */
        private const val KEEP_ALIVE_NS = 3_000_000_000L
        fun seconds(ms: Long): String = "%.1f s".format(Locale.ROOT, ms / 1000.0)
    }
}
