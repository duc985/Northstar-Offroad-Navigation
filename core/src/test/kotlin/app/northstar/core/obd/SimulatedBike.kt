package app.northstar.core.obd

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** The engine control of a made-up bike. Change the values while the adapter is being asked. */
class SimulatedBike(
    var ignition: Boolean = true, var rpm: Int = 1_300, var coolantC: Int = 80, var volts: Double = 14.1,
    var codes: List<String> = emptyList(), val can: Boolean = true,
) {
    /** Data bytes of the answer to an OBD request, one line each; null = the engine control says nothing. */
    fun answer(request: String): List<String>? {
        if (!ignition) return null
        return when (request.take(4)) {
            "010C" -> listOf("41 0C " + hex(rpm * 4, 4))
            "0105" -> listOf("41 05 " + hex(coolantC + 40, 2))
            "03" -> stored()
            // As on real bikes: the memory can't be cleared while the engine runs
            "04" -> if (rpm > 0) listOf("7F 04 22") else { codes = emptyList(); listOf("44") }
            else -> null
        }
    }

    private fun stored(): List<String> {
        val raw = codes.map { hex(("PCBU".indexOf(it[0]) shl 14) or it.drop(1).toInt(16), 4) }
        if (!can) return raw.chunked(3).ifEmpty { listOf(emptyList()) }.map { "43 " + (it + List(3 - it.size) { "00 00" }).joinToString(" ") }
        val bytes = ("43 " + hex(codes.size, 2) + raw.joinToString("") { " $it" }).split(' ')
        if (bytes.size <= 7) return listOf(bytes.joinToString(" "))
        // Longer than one frame: length, then numbered lines of 6, 7, 7 … bytes, the last one filled up
        val lines = listOf(bytes.take(6)) + bytes.drop(6).chunked(7).map { it + List(7 - it.size) { "00" } }
        return listOf("%03X".format(bytes.size)) + lines.mapIndexed { i, l -> "${"%X".format(i % 16)}: " + l.joinToString(" ") }
    }

    private fun hex(v: Int, digits: Int) = v.toString(16).uppercase().padStart(digits, '0').chunked(2).joinToString(" ")
}

/**
 * A made-up ELM327 on [bike], answering as described in the chip's data sheet: echo until ATE0, "SEARCHING..." before the first answer,
 * the prompt '>' at the end, and a command sent too early only stops the one that is running ("STOPPED").
 * Time is [now] (ms), so hours of riding take no time in a test.
 */
class SimulatedAdapter(val bike: SimulatedBike, private val now: () -> Long) {
    var banner = "ELM327 v1.5"
    /** Clones that don't know the "1" for "one answer is enough". */
    var knowsSingle = true
    /** How long finding the protocol takes. */
    var searchMs = 1_000L
    var answerMs = 60L
    /** Out of range, unplugged: writing fails. */
    var linkUp = true
    /** Hangs: the connection stands, but nothing comes any more. */
    var silent = false
    /** Changes an answer on its way (broken bytes). */
    var onTheWay: (request: String, answer: String) -> String = { _, a -> a }
    /** Everything that was asked. */
    val asked = mutableListOf<String>()

    private var echo = true
    private var found = false
    /** The running command looks for the protocol; stopped, it has found nothing. */
    private var searching = false
    private var pending = ""
    private var readyAt = 0L
    private val line = StringBuilder()

    val output = object : OutputStream() {
        override fun write(b: Int) {
            if (!linkUp) throw IOException("Broken pipe")
            if (b == '\r'.code) { ask(line.toString()); line.clear() } else line.append(b.toChar())
        }
    }

    val input = object : InputStream() {
        override fun available(): Int = if (now() >= readyAt) pending.length else 0
        override fun read(): Int {
            if (available() == 0) return -1
            return pending[0].code.also { pending = pending.drop(1) }
        }
    }

    private fun ask(raw: String) {
        asked += raw
        if (silent) return
        // Still busy: this command is lost, and the running one with it
        if (pending.isNotEmpty() && now() < readyAt) {
            pending = "STOPPED\r\r>"; readyAt = now() + 20
            if (searching) found = false
            return
        }
        searching = false
        val request = raw.uppercase().filterNot { it == ' ' }
        var ms = answerMs
        val body: String = when {
            request == "ATZ" -> { echo = true; found = false; ms = 900; "\r\r$banner" }
            request == "ATI" -> banner
            request == "ATE0" -> "OK".also { echo = false }
            request == "ATRV" -> "%.1fV".format(java.util.Locale.US, bike.volts)
            request == "ATDPN" -> if (!found) "A0" else if (bike.can) "A6" else "A5"
            request.startsWith("AT") -> "OK"
            request.length == 5 && !knowsSingle -> "?"
            else -> {
                val a = bike.answer(request)
                val first = !found
                if (first) { ms = searchMs; searching = true }
                if (a != null) found = true
                (if (first) "SEARCHING...\r" else "") + (a?.joinToString("\r") ?: if (first) "UNABLE TO CONNECT" else "NO DATA")
            }
        }
        pending = onTheWay(request, (if (echo && request != "ATZ") "$raw\r" else "") + body + "\r\r>")
        readyAt = now() + ms
    }

    /** Power taken and given back: everything set before is forgotten. */
    fun restart() { echo = true; found = false; pending = ""; line.clear() }
}
