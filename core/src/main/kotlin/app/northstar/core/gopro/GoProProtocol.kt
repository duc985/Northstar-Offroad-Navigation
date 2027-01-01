package app.northstar.core.gopro

/** One pair of Bluetooth characteristics of a GoPro (b5f9XXXX-aa8d-11e3-9046-0002a5d5c51b): write to [request], answers come from [response]. */
enum class GoProChannel(val request: Int, val response: Int) {
    COMMAND(0x0072, 0x0073), SETTING(0x0074, 0x0075), QUERY(0x0076, 0x0077), NETWORK(0x0091, 0x0092);

    companion object {
        fun ofResponse(id: Int): GoProChannel? = entries.find { it.response == id }
    }
}

/** What the camera says about itself. The serial number and the WiFi name in the same answer are left out on purpose. */
data class GoProInfo(val modelNumber: Long, val model: String, val firmware: String)

/** The answer to a message: [ok] = the camera accepted it. */
class GoProAnswer(val ok: Boolean, val status: Int, val body: ByteArray)

/**
 * Messages of GoPro's official Bluetooth interface (HERO9 and newer), read from https://gopro.github.io/OpenGoPro/ble/
 * and GoPro's own Python package open_gopro 0.22.0. What comes from the camera is untrusted: nothing here throws on bad input.
 */
object GoProProtocol {
    const val SET_SHUTTER = 0x01
    const val SLEEP = 0x05
    const val HARDWARE_INFO = 0x3C
    const val LOAD_PRESET_GROUP = 0x3E
    const val KEEP_ALIVE = 0x5B
    const val GET_STATUS = 0x13
    const val REGISTER_STATUS = 0x53
    const val STATUS_CHANGED = 0x93

    const val GROUP_VIDEO = 1000L
    const val GROUP_PHOTO = 1001L
    const val GROUP_TIMELAPSE = 1002L

    /** Bluetooth LE carries 20 bytes at a time here. */
    private const val PACKET = 20

    fun shutter(on: Boolean) = byteArrayOf(SET_SHUTTER.toByte(), 1, if (on) 1 else 0)
    fun sleep() = byteArrayOf(SLEEP.toByte())
    fun hardwareInfo() = byteArrayOf(HARDWARE_INFO.toByte())
    fun videoMode() = byteArrayOf(LOAD_PRESET_GROUP.toByte(), 2, (GROUP_VIDEO shr 8).toByte(), GROUP_VIDEO.toByte())
    /** For [GoProChannel.SETTING], every 3 seconds: otherwise the camera may fall asleep. */
    fun keepAlive() = byteArrayOf(KEEP_ALIVE.toByte(), 1, 0x42)
    fun getStatus(ids: List<GoProStatus>) = byteArrayOf(GET_STATUS.toByte()) + ids.map { it.id.toByte() }
    /** Like [getStatus], and from then on the camera reports changes by itself ([STATUS_CHANGED]). */
    fun registerStatus(ids: List<GoProStatus>) = byteArrayOf(REGISTER_STATUS.toByte()) + ids.map { it.id.toByte() }

    /** For [GoProChannel.NETWORK]: RequestPairingFinish { result = SUCCESS, phoneName }, closes the pairing page on the camera. */
    fun pairingFinished(phone: String): ByteArray {
        val name = phone.encodeToByteArray().let { it.copyOf(minOf(it.size, 100)) }
        return byteArrayOf(0x03, 0x01, 0x08, 0x00, 0x12, name.size.toByte()) + name
    }

    /** RequestSetCameraControlStatus: true = an app is in control, the camera then leaves its menus; false = given back. */
    fun control(claim: Boolean) = byteArrayOf(0xF1.toByte(), 0x69, 0x08, if (claim) 2 else 0)

    /** Cuts a message into packets, with the 13-bit header that GoPro asks for. */
    fun packets(message: ByteArray): List<ByteArray> {
        require(message.size < 8191) { "too long: ${message.size}" }
        val first = minOf(PACKET - 2, message.size)
        val out = mutableListOf(byteArrayOf((0x20 or (message.size shr 8)).toByte(), message.size.toByte()) + message.copyOfRange(0, first))
        var at = first
        var n = 0
        while (at < message.size) {
            val end = minOf(at + PACKET - 1, message.size)
            out += byteArrayOf((0x80 or (n++ and 0x0F)).toByte()) + message.copyOfRange(at, end)
            at = end
        }
        return out
    }

    /** What the answer to [message] starts with. */
    fun answerKey(channel: GoProChannel, message: ByteArray): Int =
        if (isProtobuf(channel, message)) (u(message[0]) shl 8) or u(message[1]) or 0x80 else u(message[0])

    /** The same for a received message; null = too short. */
    fun keyOf(channel: GoProChannel, received: ByteArray): Int? = when {
        received.isEmpty() -> null
        !isProtobuf(channel, received) -> u(received[0])
        else -> (u(received[0]) shl 8) or u(received[1])
    }

    /** A camera that doesn't know a protobuf message answers with its feature and a status only (GoPro Max: F1 02); null = something else. */
    fun unsupported(channel: GoProChannel, received: ByteArray): GoProAnswer? =
        if (received.size == 2 && isProtobuf(channel, received) && u(received[1]) in 1..0x7F) GoProAnswer(false, u(received[1]), ByteArray(0)) else null

    /** Null = nothing that can be read. */
    fun answer(channel: GoProChannel, received: ByteArray): GoProAnswer? {
        if (received.size < 2) return null
        if (!isProtobuf(channel, received)) return GoProAnswer(received[1].toInt() == 0, u(received[1]), received.copyOfRange(2, received.size))
        // ResponseGeneric { result = 1 }, 1 = success
        val result = if (received.size >= 4 && received[2].toInt() == 0x08) u(received[3]) else -1
        return GoProAnswer(result == 1, result, received.copyOfRange(2, received.size))
    }

    /** Status values (id, length, value …); stops at the first one that is cut off. Statuses this app doesn't know are skipped. */
    fun statusValues(body: ByteArray): Map<GoProStatus, Long> {
        val out = LinkedHashMap<GoProStatus, Long>()
        var at = 0
        while (at + 2 <= body.size) {
            val length = u(body[at + 1])
            val end = at + 2 + length
            if (end > body.size) break
            val status = GoProStatus.of(u(body[at]))
            if (status != null && length in 1..8) out[status] = number(body, at + 2, end)
            at = end
        }
        return out
    }

    /** Fields of one length byte plus content: model number, model name, (unused), firmware, serial number … */
    fun info(body: ByteArray): GoProInfo? {
        val fields = mutableListOf<ByteArray>()
        var at = 0
        while (at < body.size && fields.size < 4) {
            val end = at + 1 + u(body[at])
            if (end > body.size) return null
            fields += body.copyOfRange(at + 1, end)
            at = end
        }
        if (fields.size < 4 || fields[0].size !in 1..7) return null
        return GoProInfo(number(fields[0], 0, fields[0].size), text(fields[1]), text(fields[3]))
    }

    fun name(channel: GoProChannel, key: Int): String = when {
        channel == GoProChannel.COMMAND && key == SET_SHUTTER -> "SHUTTER"
        channel == GoProChannel.COMMAND && key == SLEEP -> "SLEEP"
        channel == GoProChannel.COMMAND && key == HARDWARE_INFO -> "HARDWARE INFO"
        channel == GoProChannel.COMMAND && key == LOAD_PRESET_GROUP -> "MODE"
        channel == GoProChannel.COMMAND && key == 0xF1E9 -> "CONTROL"
        channel == GoProChannel.SETTING && key == KEEP_ALIVE -> "KEEP ALIVE"
        channel == GoProChannel.QUERY && key == GET_STATUS -> "GET STATUS"
        channel == GoProChannel.QUERY && key == REGISTER_STATUS -> "REGISTER STATUS"
        channel == GoProChannel.QUERY && key == STATUS_CHANGED -> "STATUS CHANGED"
        channel == GoProChannel.NETWORK && key == 0x0381 -> "PAIRING FINISHED"
        else -> "$channel %X".format(key)
    }

    fun hex(b: ByteArray): String = b.joinToString(" ") { "%02X".format(it) }

    private fun isProtobuf(channel: GoProChannel, m: ByteArray) = m.size >= 2 && when (channel) {
        GoProChannel.NETWORK -> true
        GoProChannel.COMMAND -> u(m[0]) == 0xF1
        else -> false
    }

    private fun number(b: ByteArray, from: Int, to: Int): Long { var n = 0L; for (i in from until to) n = (n shl 8) or u(b[i]).toLong(); return n }
    private fun text(b: ByteArray) = b.decodeToString().filter { it in ' '..'~' }.take(40)
    private fun u(b: Byte) = b.toInt() and 0xFF
}

/** The camera's states this app asks for. */
enum class GoProStatus(val id: Int) {
    OVERHEATING(6), BUSY(8), RECORDING(10), SECONDS(13), CARD(33), SECONDS_LEFT(35), BATTERY(70), READY(82), COLD(85), GROUP(96), CONTROL(114);

    companion object {
        fun of(id: Int): GoProStatus? = entries.find { it.id == id }
    }
}

/** Puts the packets of one channel together again. */
class GoProAssembler {
    private var message = ByteArray(0)
    private var filled = 0
    private var open = false

    /** The whole message once its last packet is here, else null. Packets that fit nowhere are dropped. */
    fun feed(packet: ByteArray): ByteArray? {
        if (packet.isEmpty()) return null
        val head = packet[0].toInt() and 0xFF
        val from: Int
        if (head and 0x80 != 0) {
            if (!open) return null
            from = 1
        } else {
            open = false
            val length: Int
            when (head shr 5) {
                0 -> { length = head and 0x1F; from = 1 }
                1 -> { if (packet.size < 2) return null; length = ((head and 0x1F) shl 8) or (packet[1].toInt() and 0xFF); from = 2 }
                2 -> { if (packet.size < 3) return null; length = ((packet[1].toInt() and 0xFF) shl 8) or (packet[2].toInt() and 0xFF); from = 3 }
                else -> return null
            }
            if (length == 0) return null
            message = ByteArray(length)
            filled = 0
            open = true
        }
        val n = packet.size - from
        if (n > message.size - filled) { open = false; return null }
        packet.copyInto(message, filled, from)
        filled += n
        if (filled < message.size) return null
        open = false
        return message
    }
}
