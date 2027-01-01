package app.northstar.core.obd

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** What is known of the engine right now. Values are null until read, and again once they are no longer answered. */
data class ObdValues(val rpm: Int? = null, val coolantC: Int? = null, val volts: Double? = null)

/** The clock of [ObdReader]; the tests let it run faster. */
interface ObdClock {
    fun now(): Long
    fun sleep(ms: Long)
}

/**
 * The conversation with one connected adapter (ELM327 and clones): checks who it is, then asks for rpm in every round and for
 * coolant and voltage every few seconds. Fault codes only when [monitor] says so. Ends with an IOException once the connection is lost.
 */
class ObdReader(
    private val input: InputStream, private val output: OutputStream, private val monitor: DtcMonitor, private val clock: ObdClock,
    private val running: () -> Boolean,
) {
    private var single = true

    /** True = an OBD2 adapter answered and is set up; false = some other Bluetooth device. */
    fun open(): Boolean {
        if (!Elm327.isAdapterBanner(command("ATZ", 2_500)) && !Elm327.isAdapterBanner(command("ATI", 2_000))) return false
        Elm327.INIT.forEach { command(it, 1_500) }
        return true
    }

    /**
     * Asks until [running] ends. [clearWanted]: the rider wants the fault memory cleared, the result goes to [onCleared].
     * [onFaults] gets every answer with codes, for the log.
     */
    fun poll(clearWanted: () -> Boolean, onCleared: (Boolean) -> Unit, onFaults: (List<String>) -> Unit, onValues: (ObdValues) -> Unit) {
        val rpm = Held<Int>()
        val coolant = Held<Int>()
        val volts = Held<Double>()
        var slowAt = clock.now()
        var can: Boolean? = null
        monitor.disconnected()
        while (running()) {
            // While the engine control says nothing (ignition off), the adapter may search for its protocol again. That takes
            // seconds, and any command sent meanwhile stops the search: the values would never come after switching on
            val timeout = if (rpm.value == null) SEARCH_MS else ANSWER_MS
            var answer = command(Elm327.rpmRequest(single), timeout)
            if (single && Elm327.isUnknownCommand(answer)) { single = false; answer = command(Elm327.rpmRequest(false), timeout) }
            val read = Elm327.parseRpm(answer)
            rpm.read(read)
            if (rpm.lost) {
                // Hanging adapter: turning the echo off once more usually helps before giving up the connection
                if (rpm.misses % TRIES == 0) command("ATE0", 1_000)
                coolant.forget()
            }
            if (clock.now() >= slowAt) {
                slowAt = clock.now() + SLOW_MS
                if (read != null) coolant.read(Elm327.parseCoolant(command(Elm327.coolantRequest(single), ANSWER_MS)))
                // Measured by the adapter itself, also with the ignition off
                volts.read(Elm327.parseVoltage(command(Elm327.VOLTAGE_REQUEST, ANSWER_MS)))
            }
            val now = clock.now()
            monitor.onRpm(read, now)
            if (clearWanted()) {
                val ok = Dtc.isCleared(command(Dtc.CLEAR, 5_000))
                if (ok) monitor.cleared(now)
                onCleared(ok)
            } else if (read != null && monitor.due(now)) {
                // Only from an engine control that is there: "NO DATA" of one that is switched off doesn't mean "no faults"
                if (can == null) can = Dtc.isCan(command(Dtc.PROTOCOL, ANSWER_MS))
                val codes = Dtc.parse(command(Dtc.READ, 4_000), can)
                if (codes?.isNotEmpty() == true) onFaults(codes)
                monitor.onCodes(codes, now)
            }
            onValues(ObdValues(rpm.value, coolant.value, volts.value))
            if (silent >= SILENT_COMMANDS) throw IOException("the adapter no longer answers")
            clock.sleep(POLL_MS)
        }
    }

    /** A value that survives single lost answers, but not [TRIES] in a row: nothing old may stay on the dashboard. */
    private class Held<T : Any> {
        var value: T? = null
            private set
        var misses = 0
            private set
        val lost get() = misses >= TRIES

        fun read(new: T?) {
            if (new != null) { value = new; misses = 0 } else if (++misses >= TRIES) value = null
        }

        fun forget() { value = null }
    }

    /** Commands in a row without the prompt: even without a bike a working adapter always sends it. */
    private var silent = 0

    /** Sends [cmd] + CR and reads up to the prompt '>' (or until [timeoutMs]). */
    private fun command(cmd: String, timeoutMs: Long): String {
        while (input.available() > 0) input.read() // stale bytes of a late answer
        output.write("$cmd\r".toByteArray(Charsets.US_ASCII)); output.flush()
        val sb = StringBuilder()
        val end = clock.now() + timeoutMs
        while (running() && sb.length < MAX_ANSWER) {
            // What is there counts, also after the time: Android may have held the app up, not the adapter
            if (input.available() > 0) {
                val c = input.read()
                if (c < 0) throw IOException("closed")
                if (c.toChar() == '>') { silent = 0; return sb.toString() }
                sb.append(c.toChar())
            } else if (clock.now() < end) clock.sleep(10) else break
        }
        silent++
        return sb.toString()
    }

    private companion object {
        const val POLL_MS = 250L
        /** Coolant and voltage change slowly. */
        const val SLOW_MS = 3_000L
        const val ANSWER_MS = 1_500L
        /** Finding the protocol, above all the older ones, takes seconds. */
        const val SEARCH_MS = 8_000L
        /** A value is gone after this many requests in a row without an answer. */
        const val TRIES = 3
        const val SILENT_COMMANDS = 6
        /** Longer is no answer but noise without an end. */
        const val MAX_ANSWER = 4_096
    }
}
