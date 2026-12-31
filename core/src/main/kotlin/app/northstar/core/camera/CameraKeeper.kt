package app.northstar.core.camera

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Finds, wakes and connects one camera: Bluetooth in the app, an imitated camera in the tests. All of it blocks. */
interface CameraRadio {
    /**
     * Waits until the camera shows itself; false = not within [ms] or no longer [wanted]. [wake]: also send the wake signal
     * from the first moment on. Throws an [IllegalStateException] with a text for the rider, e.g. "Bluetooth is off".
     */
    fun find(wake: Boolean, ms: Long, wanted: () -> Boolean): Boolean
    /**
     * A new connection to the camera found last; null = failed. Throws an [IllegalStateException] with a text for the rider
     * where trying again can't help, e.g. pairing was refused.
     */
    fun open(need: TalkNeeds): CameraTalk?
    /** Ends the connection, if there is one. */
    fun close()
}

enum class CameraPhase {
    /** Nothing going on; the camera may be connected, asleep or in use by its maker's app. */
    READY,
    WAKING, STARTING,
    /** Only after the camera itself has said so. */
    RECORDING,
    STOPPING,
    /** Asking a camera that got lost. */
    LOOKING,
    /** Lost while recording: it probably goes on, nobody knows. */
    UNKNOWN,
    UNREACHABLE,
    /** Connected, but it answers nothing (e.g. after its maker's app was used). */
    SILENT,
    /** It answered, but does not record (e.g. no memory card). */
    NOT_STARTED;

    /** The camera records, or may do so. */
    val recording get() = this == RECORDING || this == STOPPING || this == UNKNOWN || this == LOOKING
    val onTheWay get() = this == WAKING || this == STARTING
    val problem get() = this == UNREACHABLE || this == SILENT || this == NOT_STARTED
}

/** What is known about one camera. */
data class CameraView(
    val phase: CameraPhase = CameraPhase.READY,
    val connected: Boolean = false,
    /** Start of the recording on the clock given to [CameraKeeper]; null = not recording. */
    val sinceMs: Long? = null,
    /** Percent, from the last contact. */
    val battery: Int? = null,
    /** What the rider has to do or what went wrong. */
    val note: String? = null,
    /** The rider wanted to start it and it was nowhere to be found, e.g. left at home. Never for a camera that may still be recording. */
    val away: Boolean = false,
    /** What the camera calls itself, if nobody has tried this kind with Northstar yet. */
    val untried: String? = null,
)

/**
 * Looks after one paired camera on a thread of its own ([run]): connects it when it is needed (waking it if it sleeps), starts
 * and stops it, follows what it says and lets it go afterwards, so that its maker's app can use it.
 *
 * It starts a recording only on [Command.START] and never because a connection came back, and it stops one only on
 * [Command.STOP]. A connection lost while recording never counts as "stopped".
 */
class CameraKeeper(
    private val radio: CameraRadio,
    private val authId: String,
    /** The camera was recording when the app ended: ask it, without waking it. */
    recordingBefore: Boolean = false,
    private val log: (String) -> Unit = {},
    /** Shorter waits in the tests. */
    private val timeScale: Double = 1.0,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val onView: (CameraView) -> Unit,
) {
    enum class Command {
        START, STOP,
        /** Ask a lost camera now. */
        CHECK,
        /** First connection after pairing: the camera may ask its owner for permission. */
        GREET,
        /** Look at the settings again. */
        NUDGE,
    }

    private val commands = LinkedBlockingQueue<Command>()
    @Volatile private var running = true
    @Volatile private var session: CameraTalk? = null

    /** Hold the connection, so that a recording starts at once ("Keep camera ready", while riding). */
    @Volatile var keep = false
        set(value) { if (value != field) { field = value; commands.offer(Command.NUDGE) } }

    @Volatile var view = CameraView(if (recordingBefore) CameraPhase.UNKNOWN else CameraPhase.READY)
        private set(value) { if (value != field) { field = value; onView(value) } }

    /** When a lost camera is asked next, and how often that failed in a row. */
    private var nextLook = 0L
    private var looks = 0
    private var nextKeep = 0L
    private var keepMisses = 0

    fun send(c: Command) {
        commands.offer(c)
        // Called off while still looking for the camera: a wait inside the handshake ends as well
        if (c == Command.STOP && view.phase == CameraPhase.WAKING) session?.cancel()
    }

    /** Ends [run]; a recording goes on. Any thread. */
    fun close() { running = false; session?.cancel(); commands.offer(Command.NUDGE) }

    /** The camera's thread. */
    fun run() {
        onView(view)
        nextLook = clock()
        while (running) {
            val c = try { next() } catch (_: InterruptedException) { return }
            if (!running) return
            try {
                round(c)
            } catch (_: InterruptedException) {
                return
            } catch (e: Exception) {
                log("error: $e")
                missed(c, (e as? IllegalStateException)?.message ?: "Bluetooth error")
            } finally {
                session = null
                runCatching { radio.close() }
                view = view.copy(connected = false)
            }
        }
    }

    /** Waits for the next command; null = something is due by itself. */
    private fun next(): Command? {
        val due = when {
            view.phase == CameraPhase.UNKNOWN && looks < MAX_LOOKS -> nextLook
            keep && view.phase != CameraPhase.UNKNOWN -> nextKeep
            else -> return commands.take()
        }
        return commands.poll((due - clock()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
    }

    private fun round(c: Command?) {
        when (c) {
            Command.NUDGE -> return
            Command.STOP -> { if (!view.phase.recording) return; show(CameraPhase.STOPPING) }
            Command.CHECK -> show(CameraPhase.LOOKING)
            Command.START, Command.GREET -> show(CameraPhase.WAKING)
            null -> {}
        }
        val lost = c == null && view.phase == CameraPhase.UNKNOWN
        // A lost camera that is asked by itself is not woken: its owner may have switched it off
        val s = reach(wake = !lost, patience = if (lost) 15_000 else 40_000, tries = if (c == null) 1 else 3, greet = c == Command.GREET) ?: return missed(c, null)
        looks = 0; keepMisses = 0
        attend(s, c)
    }

    private var silent = false
    /** The camera showed itself in this [reach]. */
    private var found = false
    /** Lost while recording and not heard of since. */
    private var mayRecord = recordingBefore

    /** The camera answers: the session with it. Null = not found, silent ([silent]) or called off. */
    private fun reach(wake: Boolean, patience: Long, tries: Int, greet: Boolean): CameraTalk? {
        silent = false; found = false
        val wanted = { running && commands.peek().let { it != Command.STOP && it != Command.START } }
        for (n in 1..tries) {
            if (!radio.find(wake, scaled(if (n == 1) patience else 20_000), wanted)) return null
            found = true
            val s = radio.open(TalkNeeds(authId, log, { p -> if (p != view.note) view = view.copy(note = p) }, timeScale, wanted))
            if (s == null) { log("connection $n failed") } else {
                session = s
                if (!wanted()) return null
                view = view.copy(connected = true)
                if (s.handshake(mayAsk = greet && n == 1)) return s
                silent = s.connected
                session = null
                log("connection $n: no answer")
            }
            // An old connection stays silent: only a new one can help
            radio.close()
            view = view.copy(connected = false)
            if (n < tries) Thread.sleep(scaled(2_000))
            if (!wanted()) { silent = false; return null }
        }
        return null
    }

    /** The camera was not reached for [c]. */
    private fun missed(c: Command?, problem: String?) {
        // Called off by the rider or closed: nothing went wrong
        if (c != null) nextKeep = clock() + scaled(60_000)
        val calledOff = problem == null && commands.peek().let { it == Command.STOP || it == Command.START }
        when {
            // It went wrong in the middle of a recording, which probably goes on
            problem != null && (view.phase == CameraPhase.STARTING || view.phase == CameraPhase.RECORDING || view.phase == CameraPhase.STOPPING) -> {
                show(CameraPhase.UNKNOWN, problem); looks = 0; nextLook = clock() + scaled(10_000)
            }
            c == null && view.phase == CameraPhase.UNKNOWN -> { looks++; nextLook = clock() + scaled(minOf(120_000L, 5_000L shl looks.coerceAtMost(5))) }
            c == null -> { keepMisses++; nextKeep = clock() + scaled(minOf(600_000L, 30_000L shl keepMisses.coerceAtMost(5))) }
            // Stopping failed: it may still record
            c == Command.STOP -> { show(CameraPhase.UNKNOWN, problem); looks = 0; nextLook = clock() + scaled(10_000) }
            calledOff -> show(CameraPhase.READY)
            silent -> show(CameraPhase.SILENT)
            // Bluetooth switched off says nothing about the camera
            else -> show(CameraPhase.UNREACHABLE, problem, away = c == Command.START && problem == null && !found && !mayRecord)
        }
    }

    /** Connected: carries out [first] and what comes after it, until the camera is no longer needed or gets lost. */
    private fun attend(s: CameraTalk, first: Command?) {
        var c = first
        var idleSince = clock()
        var asked = clock()
        var batteryAsked = -1L
        var unanswered = 0
        // Not before the command is carried out: the tile would show "ready" for a moment while starting
        val done = when (first) { Command.START -> s.status?.recording == true; Command.STOP -> s.status?.recording != true; else -> true }
        if (done) follow(s)
        while (running && s.connected) {
            s.resume()
            when (c) {
                Command.START -> if (view.phase != CameraPhase.RECORDING) {
                    show(CameraPhase.STARTING)
                    val r = s.start()
                    log("start: ${r.detail}")
                    if (!r.ok && s.connected) show(CameraPhase.NOT_STARTED, s.trouble ?: "The camera does not record. Is there room on the memory card?")
                }
                Command.STOP -> if (s.status?.recording == true) {
                    show(CameraPhase.STOPPING)
                    val r = s.stop()
                    log("stop: ${r.detail}")
                }
                else -> {}
            }
            if (!s.connected || !running) break
            if (c != null && c != Command.NUDGE) idleSince = clock()
            follow(s)
            if (batteryAsked < 0 || clock() - batteryAsked > scaled(60_000)) { s.queryBattery()?.let { view = view.copy(battery = it) }; batteryAsked = clock() }
            c = commands.poll()
            if (c != null) continue
            s.pump(300)
            if (clock() - asked > scaled(3_000)) {
                unanswered = if (s.queryStatus() == null) unanswered + 1 else 0
                asked = clock()
                if (unanswered >= 3) { log("camera silent"); break }
            }
            follow(s)
            if (view.phase == CameraPhase.RECORDING) idleSince = clock()
            else if (!keep && clock() - idleSince > scaled(2_000)) { log("released"); return }
        }
        if (!running) return
        if (view.phase.recording || view.phase == CameraPhase.STARTING) {
            log("lost while recording")
            show(CameraPhase.UNKNOWN)
            nextLook = clock() + scaled(2_000)
        } else {
            if (view.phase.onTheWay) show(CameraPhase.UNREACHABLE)
            nextKeep = clock() + scaled(10_000)
        }
    }

    /** What the camera says about recording, also when somebody used the button on the camera itself. */
    private fun follow(s: CameraTalk) {
        if (s.untried != view.untried) view = view.copy(untried = s.untried)
        val st = s.status ?: return
        mayRecord = false
        if (st.recording) {
            val since = clock() - st.seconds * 1000L
            // The camera counts whole seconds and reports them late: no jumping back and forth
            val shown = view.sinceMs?.takeIf { kotlin.math.abs(it - since) < 5_000 } ?: since
            view = view.copy(phase = CameraPhase.RECORDING, sinceMs = shown, note = null, away = false)
        } else if (view.phase.recording || view.phase.onTheWay || view.phase == CameraPhase.SILENT || view.phase == CameraPhase.UNREACHABLE) {
            show(CameraPhase.READY)
        }
    }

    private fun show(p: CameraPhase, note: String? = null, away: Boolean = false) {
        if (p == CameraPhase.UNKNOWN) mayRecord = true
        // The time goes on while a stop is on its way or the camera is lost
        view = view.copy(phase = p, note = note, sinceMs = view.sinceMs.takeIf { p.recording }, away = away)
    }

    private fun scaled(ms: Long) = (ms * timeScale).toLong()

    private companion object {
        /** About half an hour for a lost camera. */
        const val MAX_LOOKS = 20
    }
}
