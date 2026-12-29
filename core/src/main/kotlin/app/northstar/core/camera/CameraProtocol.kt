package app.northstar.core.camera

import app.northstar.core.mesh.ProtoReader

/**
 * Bluetooth LE control protocol of Insta360 cameras (X5, Ace Pro 2) – not documented by the maker. Written from what
 * open-source projects observed on real cameras: insta360-x5-toolkit (X5, firmware 2026-10) and KarooInsta360Ctl (Ace Pro 2,
 * capture of the official app). A firmware update may change it.
 *
 * The camera is the GATT server: commands go to [WRITE_UUID], answers and notifications come from [NOTIFY_UUID].
 * Every frame: total length (u32 LE, itself included), type (04 message, 05 keep-alive, 06 sync), 00 00; a message goes on with
 * code (u16), 02, sequence number (u24), flags (0x80 = last fragment), 00 00 and a protobuf body.
 */
object CameraProtocol {
    const val SERVICE_UUID = "0000be80-0000-1000-8000-00805f9b34fb"
    const val WRITE_UUID = "0000be81-0000-1000-8000-00805f9b34fb"
    const val NOTIFY_UUID = "0000be82-0000-1000-8000-00805f9b34fb"

    const val START_CAPTURE = 0x04
    const val STOP_CAPTURE = 0x05
    const val GET_OPTIONS = 0x08
    const val GET_CAPTURE_STATUS = 0x0F
    const val CHECK_AUTHORIZATION = 0x27
    const val REQUEST_AUTHORIZATION = 0x56

    const val OK = 200

    /** From here on: messages the camera sends by itself. */
    const val NOTIFICATIONS = 0x2000
    const val NOTIFY_CAPTURE_STOPPED = 0x2009
    const val NOTIFY_CAPTURE_STATUS = 0x2010
    const val NOTIFY_AUTHORIZATION = 0x2011

    const val HEADER = 16
    /** Longest frame taken from the air. */
    const val MAX_FRAME = 16 * 1024

    private const val TYPE_MESSAGE = 4
    private const val TYPE_KEEP_ALIVE = 5
    private const val TYPE_SYNC = 6
    private val SYNC_WORD = "syNceNdinS".toByteArray(Charsets.US_ASCII)

    fun sync(): ByteArray = frame(TYPE_SYNC, SYNC_WORD)
    fun keepAlive(): ByteArray = frame(TYPE_KEEP_ALIVE, ByteArray(0))

    fun message(code: Int, seq: Int, body: ByteArray = ByteArray(0), flags: Int = 0x80): ByteArray = frame(
        TYPE_MESSAGE,
        byteArrayOf(
            code.toByte(), (code shr 8).toByte(), 2,
            seq.toByte(), (seq shr 8).toByte(), (seq shr 16).toByte(), flags.toByte(), 0, 0,
        ) + body,
    )

    private fun frame(type: Int, rest: ByteArray): ByteArray {
        val n = 7 + rest.size
        return byteArrayOf(n.toByte(), (n shr 8).toByte(), (n shr 16).toByte(), (n shr 24).toByte(), type.toByte(), 0, 0) + rest
    }

    /** "May I?" – [id] is what the camera remembers this device by. */
    fun checkAuthorizationBody(id: String): ByteArray {
        val b = id.toByteArray(Charsets.US_ASCII)
        require(b.size in 1..100)
        return byteArrayOf(0x0A, b.size.toByte()) + b + byteArrayOf(0x18, 2) // field 3: asked by an app
    }

    /** Makes the camera ask its owner on its screen. */
    fun requestAuthorizationBody(): ByteArray = byteArrayOf(0x08, 1)

    /** Asks GET_OPTIONS for the battery (option 11). */
    fun batteryBody(): ByteArray = byteArrayOf(0x08, 11)

    /**
     * What the camera is doing, from the answer to [GET_CAPTURE_STATUS] (wrapped in field 1) or a
     * [NOTIFY_CAPTURE_STATUS]; null = unreadable. An empty message is "idle" (zeros are left out in protobuf).
     */
    fun captureStatus(body: ByteArray): CaptureStatus? = runCatching { statusOf(ProtoReader(body), 0) }.getOrNull()

    private fun statusOf(r: ProtoReader, depth: Int): CaptureStatus {
        var state = 0
        var seconds = 0
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == 2 && depth < 2 -> return statusOf(r.message(), depth + 1)
                field == 1 && wire == 0 -> state = r.varint().toInt()
                field == 2 && wire == 0 -> seconds = r.varint().toInt()
                else -> r.skip(wire)
            }
        }
        return CaptureStatus(state, seconds)
    }

    /** Battery percent from the answer to GET_OPTIONS; null = not in it or nonsense. */
    fun batteryPercent(body: ByteArray): Int? = runCatching {
        val battery = sub(ProtoReader(body), 2)?.let { sub(it, 11) } ?: return null
        var level: Long? = null
        var scale = 100L
        while (!battery.atEnd) {
            val (field, wire) = battery.tag()
            when {
                field == 2 && wire == 0 -> level = battery.varint()
                field == 3 && wire == 0 -> scale = battery.varint()
                else -> battery.skip(wire)
            }
        }
        val l = level ?: return null
        if (scale !in 1..100_000 || l !in 0..scale) null else (l * 100 / scale).toInt()
    }.getOrNull()

    /** Field 1 of a simple answer as a number (authorization); 0 = missing, null = unreadable. */
    fun firstNumber(body: ByteArray): Long? = runCatching {
        val r = ProtoReader(body)
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            if (field == 1 && wire == 0) return r.varint()
            r.skip(wire)
        }
        0L
    }.getOrNull()

    /** File name in the answer to STOP_CAPTURE, e.g. "VID_20261009_144131_00_054.insv"; null = none. */
    fun recordedFile(body: ByteArray): String? = FILE.find(String(body, Charsets.ISO_8859_1))?.value

    private val FILE = Regex("""VID_\d{8}_\d{6}[\w.]{0,40}""")

    private fun sub(r: ProtoReader, wanted: Int): ProtoReader? {
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            if (field == wanted && wire == 2) return r.message()
            r.skip(wire)
        }
        return null
    }

    /** Company id the wake signal is sent under (Apple's: it is shaped like an iBeacon). */
    const val WAKE_COMPANY = 0x004C

    /**
     * What a sleeping camera with "Bluetooth Wakeup" switched on listens for, as manufacturer data under [WAKE_COMPANY]:
     * "ORBIT" and the last six characters of its Bluetooth name ("X5 AB12CD"), which are the end of its serial number.
     * Known from the maker's remote (insta360_ble_esp32, instago3s-fpv-bridge, esp32-insta360-ble-remote; seen to work with
     * X3, X5 and GO 3S). null = the name does not end like that.
     */
    fun wakeData(cameraName: String): ByteArray? {
        val serial = cameraName.trim().substringAfterLast(' ', "")
        if (serial.length != 6 || !serial.all { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' }) return null
        return byteArrayOf(0x02, 0x15, 0x09) + "ORBIT".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x09, 0xFF.toByte(), 0x0F, 0) +
            serial.toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 0, 0, 0, 0xE4.toByte(), 0x01)
    }

    fun codeName(code: Int): String = when (code) {
        START_CAPTURE -> "START"
        STOP_CAPTURE -> "STOP"
        GET_OPTIONS -> "GET_OPTIONS"
        GET_CAPTURE_STATUS -> "GET_STATUS"
        CHECK_AUTHORIZATION -> "CHECK_AUTH"
        REQUEST_AUTHORIZATION -> "REQUEST_AUTH"
        OK -> "OK"
        NOTIFY_CAPTURE_STOPPED -> "capture stopped"
        NOTIFY_CAPTURE_STATUS -> "capture status"
        NOTIFY_AUTHORIZATION -> "authorization"
        else -> "0x%04X".format(code)
    }

    fun hex(b: ByteArray, max: Int = 200): String =
        b.take(max).joinToString(" ") { "%02X".format(it) } + if (b.size > max) " … (${b.size} bytes)" else ""
}

/** [state]: 0 = idle, 1 = normal video, others = timelapse, photo, … */
data class CaptureStatus(val state: Int, val seconds: Int) {
    val recording: Boolean get() = state != 0
}

sealed interface CameraFrame {
    class Message(val code: Int, val seq: Int, val body: ByteArray) : CameraFrame
    data object KeepAlive : CameraFrame
    data object Sync : CameraFrame
    /** A type nobody has explained yet, or bytes that are no frame – for the log. */
    class Unknown(val raw: ByteArray) : CameraFrame
}

/** Puts the pieces the camera sends (often 20 bytes each) together again. The input is not trusted: everything is bounded. */
class CameraFrameReader {
    private var buf = ByteArray(0)
    private var part: CameraFrame.Message? = null

    fun reset() { buf = ByteArray(0); part = null }

    fun feed(chunk: ByteArray): List<CameraFrame> {
        buf += chunk
        val out = mutableListOf<CameraFrame>()
        while (buf.size >= 7) {
            val n = u16(0) or (u16(2) shl 16)
            if (n !in 7..CameraProtocol.MAX_FRAME || buf[5].toInt() != 0 || buf[6].toInt() != 0) {
                // Out of step: drop what is there, the next notification starts a new frame
                out += CameraFrame.Unknown(buf)
                buf = ByteArray(0)
                break
            }
            if (buf.size < n) break
            read(buf.copyOf(n))?.let { out += it }
            buf = buf.copyOfRange(n, buf.size)
        }
        return out
    }

    private fun u16(at: Int) = (buf[at].toInt() and 0xff) or ((buf[at + 1].toInt() and 0xff) shl 8)

    private fun read(f: ByteArray): CameraFrame? {
        fun u(at: Int) = f[at].toInt() and 0xff
        return when {
            u(4) == 5 -> CameraFrame.KeepAlive
            u(4) == 6 -> CameraFrame.Sync
            u(4) != 4 || f.size < CameraProtocol.HEADER -> CameraFrame.Unknown(f)
            else -> {
                val code = u(7) or (u(8) shl 8)
                val seq = u(10) or (u(11) shl 8) or (u(12) shl 16)
                val before = part?.takeIf { it.code == code && it.seq == seq }?.body ?: ByteArray(0)
                val m = CameraFrame.Message(code, seq, before + f.copyOfRange(CameraProtocol.HEADER, f.size))
                val more = u(13) and 0x80 == 0 && m.body.size < CameraProtocol.MAX_FRAME
                part = if (more) m else null
                if (more) null else m
            }
        }
    }
}
