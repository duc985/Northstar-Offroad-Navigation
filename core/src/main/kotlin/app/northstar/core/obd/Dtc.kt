package app.northstar.core.obd

import app.northstar.core.json.Json

/** Stored engine fault codes (DTC, OBD2 mode 03) and clearing them (mode 04). */
object Dtc {
    const val READ = "03"
    const val CLEAR = "04"
    /** Number of the protocol the adapter uses – CAN answers are built differently. */
    const val PROTOCOL = "ATDPN"

    /** True = CAN (protocols 6…C), false = an older one, null = no usable answer. */
    fun isCan(answer: String): Boolean? {
        val n = answer.trim().trimEnd('>').trim().lines().lastOrNull()?.trim()?.uppercase() ?: return null
        val digit = Regex("A?([0-9A-C])").matchEntire(n)?.groupValues?.get(1) ?: return null
        return if (digit == "0") null else digit[0] !in '1'..'5'
    }

    /**
     * The codes in the answer to [READ], e.g. ["P0301"]; empty = the engine control has none stored; null = no valid
     * answer (not connected, cut off …). CAN: "43", number of codes, codes; long answers come in numbered lines ("0:…",
     * "1:…"). Older protocols: "43" and always three codes, filled up with 0000. [can] null: told apart by the length.
     */
    fun parse(answer: String, can: Boolean?): List<String>? {
        val lines = answer.uppercase().replace(">", "").split('\r', '\n').map { l -> l.filterNot { it.isWhitespace() } }.filter { it.isNotEmpty() }
        // Without stored codes some engine controls simply don't answer
        if (lines.any { it == "NODATA" }) return emptyList()
        val messages = mutableListOf<StringBuilder>()
        var length: Int? = null
        for (l in lines) {
            val numbered = Regex("([0-9A-F]):([0-9A-F]*)").matchEntire(l)
            when {
                numbered != null -> {
                    if (numbered.groupValues[1] == "0" && numbered.groupValues[2].startsWith("43")) messages += StringBuilder()
                    else if (length == null || messages.isEmpty()) continue
                    messages.last().append(numbered.groupValues[2])
                }
                // Length of a long answer in bytes, before its numbered lines
                l.length == 3 && l.all { it in HEX } -> length = l.toInt(16)
                l.startsWith("43") && l.all { it in HEX } -> { length = null; messages += StringBuilder(l) }
            }
        }
        if (messages.isEmpty()) return null
        val out = LinkedHashSet<String>()
        for (m in messages) {
            val data = m.substring(2)
            val bytes = data.length / 2
            if (bytes == 0) return null
            val codes = if (can ?: (bytes % 2 == 1)) {
                val count = data.substring(0, 2).toInt(16)
                if (2 + count * 4 > data.length) return null // cut off
                data.substring(2, 2 + count * 4)
            } else data.substring(0, bytes / 2 * 4)
            codes.chunked(4).filter { it != "0000" }.mapTo(out, ::code)
        }
        return out.toList()
    }

    /** The engine control confirms [CLEAR] with "44" (several may answer). */
    fun isCleared(answer: String): Boolean =
        answer.uppercase().split('\r', '\n').any { l -> l.filterNot { it.isWhitespace() }.trimEnd('>') == "44" }

    /** Four hex digits → code: the first two bits are the letter. */
    private fun code(hex: String): String {
        val first = hex[0].digitToInt(16)
        return "${"PCBU"[first shr 2]}${first and 3}${hex.substring(1)}"
    }

    /** Code → text from the JSON file (one flat object). */
    fun texts(json: String): Map<String, String> =
        (Json.parse(json) as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) -> if (k is String && v is String) k.uppercase() to v else null }.toMap()

    /** What can be said about a code without a text: its area, and whether it is the manufacturer's own. */
    fun generic(code: String): String {
        val area = when (code.firstOrNull()) { 'P' -> "engine/transmission"; 'C' -> "chassis"; 'B' -> "body"; 'U' -> "network"; else -> return "Unknown code" }
        val own = code.getOrNull(1) == '1' || (code[0] != 'P' && code.getOrNull(1) == '2') || (code[0] == 'P' && code.getOrNull(1) == '3')
        return if (own) "Manufacturer's own code ($area) – see the service manual" else "No description for this code ($area)"
    }

    private const val HEX = "0123456789ABCDEF"
}

/**
 * When to read the fault codes and which to report. Not right after connecting (codes of the cranking phase and a
 * voltage dip would be false alarms): first once the engine has run without a break for [warmUpMs], then every
 * [intervalMs]. A fault counts only when two queries in a row see it – after a new one the second follows
 * after [confirmMs].
 */
class DtcMonitor(
    private val warmUpMs: Long = 120_000,
    private val intervalMs: Long = 180_000,
    private val confirmMs: Long = 60_000,
) {
    private var runningSince: Long? = null
    private var lastRpmAt = 0L
    private var nextAt = 0L
    private var previous: Set<String> = emptySet()

    /** Faults seen in two queries in a row. Stays while the engine is off (reading and clearing with the ignition on). */
    var confirmed: List<String> = emptyList()
        private set

    /** Whether the fault memory was read at all: before that, "no faults" would only be a guess. */
    var checked = false
        private set

    /** Every engine speed reading (null = no answer). */
    fun onRpm(rpm: Int?, nowMs: Long) {
        if (rpm == null) { if (nowMs - lastRpmAt > RPM_GAP_MS) runningSince = null; return }
        lastRpmAt = nowMs
        if (rpm < RUNNING_RPM) runningSince = null else if (runningSince == null) runningSince = nowMs
    }

    /** The connection was lost or is new: the engine has to run for a while again. */
    fun disconnected() { runningSince = null }

    /** Time to read the codes? */
    fun due(nowMs: Long): Boolean = runningSince?.let { nowMs - it >= warmUpMs } == true && nowMs >= nextAt

    /** Result of a query; null (no valid answer) changes nothing. */
    fun onCodes(codes: List<String>?, nowMs: Long) {
        nextAt = nowMs + intervalMs
        if (codes == null) return
        checked = true
        confirmed = codes.filter { it in previous }
        if (codes.any { it !in previous }) nextAt = nowMs + confirmMs
        previous = codes.toSet()
    }

    /** The memory was cleared: a fault that is still there has to be seen twice again. */
    fun cleared(nowMs: Long) { confirmed = emptyList(); previous = emptySet(); nextAt = nowMs + confirmMs }

    private companion object {
        /** Slower is cranking or stalling, not running. */
        const val RUNNING_RPM = 600
        const val RPM_GAP_MS = 10_000L
    }
}
