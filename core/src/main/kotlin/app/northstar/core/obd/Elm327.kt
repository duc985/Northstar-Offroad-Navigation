package app.northstar.core.obd

/**
 * ELM327 protocol (classic Bluetooth SPP adapters): the commands Northstar sends and the parsing of the answers.
 * Pure Kotlin so it stays testable on the JVM. Answers are ASCII lines ending with the prompt '>';
 * spaces, echoes and line breaks vary between adapters and clones, so parsing works on the hex digits only.
 */
object Elm327 {
    /** Serial Port Profile UUID of classic Bluetooth OBD2 adapters. */
    const val SPP_UUID = "00001101-0000-1000-8000-00805F9B34FB"

    /** Sent once after connecting (after the reset): echo off, linefeeds off, headers off, automatic protocol. */
    val INIT = listOf("ATE0", "ATL0", "ATH0", "ATSP0")

    /** Engine speed and coolant temperature (mode 01). With [single] the adapter waits for one answer only (faster). */
    fun rpmRequest(single: Boolean) = if (single) "010C1" else "010C"
    fun coolantRequest(single: Boolean) = if (single) "01051" else "0105"
    /** Voltage at the OBD socket (= battery), measured by the adapter itself – works without the ECU. */
    const val VOLTAGE_REQUEST = "ATRV"

    private val BANNERS = listOf("ELM32", "STN1", "STN2", "OBDLINK", "VLINK", "V-LINK", "OBDII", "OBD-II")
    private val LIKELY_NAMES = listOf("OBD", "ELM", "VLINK", "V-LINK", "VLINKER", "KONNWEI", "VGATE", "ICAR", "SCAN")

    /** The answer to ATZ / ATI comes from an OBD2 interface (not just any Bluetooth serial device). */
    fun isAdapterBanner(answer: String): Boolean = BANNERS.any { answer.uppercase().contains(it) }

    /** Bluetooth name of a typical OBD2 adapter (tried first when searching the paired devices). */
    fun isLikelyAdapterName(name: String?): Boolean = name != null && LIKELY_NAMES.any { name.uppercase().contains(it) }

    /** The adapter did not understand the command (e.g. clones without the "1" answer count). */
    fun isUnknownCommand(answer: String): Boolean = answer.trim().trimEnd('>').trim() == "?"

    /** Engine speed in rpm from "41 0C XX YY": (XX * 256 + YY) / 4. */
    fun parseRpm(answer: String): Int? = payload(answer, "410C", 2)?.let { (it[0] * 256 + it[1]) / 4 }

    /** Coolant temperature in °C from "41 05 XX": XX - 40. */
    fun parseCoolant(answer: String): Int? = payload(answer, "4105", 1)?.let { it[0] - 40 }

    /** Battery voltage from the ATRV answer ("13.8V") or from PID 01 42 ("41 42 XX YY", millivolts). */
    fun parseVoltage(answer: String): Double? {
        payload(answer, "4142", 2)?.let { return (it[0] * 256 + it[1]) / 1000.0 }
        val m = Regex("""(\d{1,2}[.,]\d)\s*V""", RegexOption.IGNORE_CASE).find(answer) ?: return null
        return m.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it in 3.0..30.0 }
    }

    /** The [bytes] data bytes after [header] (hex, spaces ignored), or null if the answer does not contain them. */
    private fun payload(answer: String, header: String, bytes: Int): IntArray? {
        val hex = answer.uppercase().filter { it in '0'..'9' || it in 'A'..'F' || it == '\r' || it == '\n' }
        for (line in hex.split('\r', '\n')) {
            val i = line.indexOf(header)
            if (i < 0) continue
            val data = line.substring(i + header.length)
            if (data.length < bytes * 2) continue
            return IntArray(bytes) { data.substring(it * 2, it * 2 + 2).toInt(16) }
        }
        return null
    }
}
