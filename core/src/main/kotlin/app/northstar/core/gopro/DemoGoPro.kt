package app.northstar.core.gopro

import java.util.concurrent.LinkedBlockingQueue

/**
 * An imitated GoPro for the unit tests and the test app's debug build, behaving as GoPro's documentation describes the real
 * ones. Proves the logic, not that a real camera behaves like this.
 */
class DemoGoPro(
    /** Silent for so long after connecting, like a camera that is starting. */
    private val startsMs: Long = 0,
    private var group: Long = GoProProtocol.GROUP_VIDEO,
    private val card: Int = 0,
    /** Refuses to record until an app takes control, like a camera with an open menu. */
    private val menuOpen: Boolean = false,
    /** Says OK to start but doesn't record. */
    private val onlySaysOk: Boolean = false,
    /** Doesn't know this status and refuses every question that contains it. */
    private val unknownStatus: GoProStatus? = null,
    /** Reports changes by itself. */
    private val reports: Boolean = true,
    /** Still reads its card for so long after connecting and refuses to record until then, like a GoPro Max after waking up. */
    private val cardMs: Long = 0,
    /** Like a GoPro Max: refuses the keep alive and doesn't know "control". */
    private val max: Boolean = false,
) : GoProLink {
    override val incoming = LinkedBlockingQueue<GoProPacket>()
    @Volatile override var up = true
    @Volatile var recording = false
        private set
    /** Every message received, without the keep alives. */
    val received = mutableListOf<Pair<GoProChannel, ByteArray>>()
    @Volatile var keepAlives = 0
        private set
    private val assemblers = GoProChannel.entries.associateWith { GoProAssembler() }
    private var began = System.nanoTime()
    private val age get() = (System.nanoTime() - began) / 1_000_000
    private val cardReady get() = age >= cardMs
    private var since = 0L
    private var controlled = false
    @Volatile private var registered = false

    init { readCard() }

    private fun readCard() {
        if (cardMs > 0) Thread { Thread.sleep(cardMs + 20); if (registered && reports) report(GoProStatus.CARD) }.apply { isDaemon = true }.start()
    }

    /** A new connection: nothing is registered any more, and unless it records the camera was asleep and reads its card anew. */
    fun connected() {
        incoming.clear()
        registered = false
        up = true
        if (!recording) { began = System.nanoTime(); readCard() }
    }

    private fun report(s: GoProStatus) = answer(GoProChannel.QUERY, byteArrayOf(GoProProtocol.STATUS_CHANGED.toByte(), 0) + value(s))

    override fun write(channel: GoProChannel, packet: ByteArray): Boolean {
        if (!up) return false
        require(packet.size <= 20)
        val m = assemblers.getValue(channel).feed(packet) ?: return true
        if (age >= startsMs) message(channel, m)
        return true
    }

    /** The record button on the camera. */
    fun press() {
        recording = !recording
        since = System.currentTimeMillis()
        if (registered && reports) report(GoProStatus.RECORDING)
    }

    private fun message(channel: GoProChannel, m: ByteArray) {
        val id = m[0].toInt() and 0xFF
        if (channel == GoProChannel.SETTING) { keepAlives++; answer(channel, byteArrayOf(m[0], if (max) 1 else 0)); return }
        synchronized(received) { received += channel to m }
        when {
            channel == GoProChannel.NETWORK -> answer(channel, byteArrayOf(0x03, 0x81.toByte(), 0x08, 0x01))
            channel == GoProChannel.QUERY -> {
                val asked = m.drop(1).mapNotNull { GoProStatus.of(it.toInt() and 0xFF) }
                if (unknownStatus in asked) { answer(channel, byteArrayOf(m[0], 2)); return }
                if (id == GoProProtocol.REGISTER_STATUS) registered = true
                answer(channel, asked.fold(byteArrayOf(m[0], 0)) { a, s -> a + value(s) })
            }
            id == 0xF1 && max -> answer(channel, byteArrayOf(m[0], 2))
            id == 0xF1 -> { controlled = m[3].toInt() == 2; answer(channel, byteArrayOf(m[0], 0xE9.toByte(), 0x08, 0x01)) }
            id == GoProProtocol.HARDWARE_INFO -> answer(channel, byteArrayOf(m[0], 0, 4, 0, 0, 0, if (max) 51 else 99) + REST)
            id == GoProProtocol.SET_SHUTTER -> {
                val on = m[2].toInt() == 1
                if (on && !cardReady) { answer(channel, byteArrayOf(m[0], 2)); return }
                if (on && menuOpen && !controlled) { answer(channel, byteArrayOf(m[0], 1)); return }
                answer(channel, byteArrayOf(m[0], 0))
                if (on != recording && !(on && onlySaysOk)) press()
            }
            id == GoProProtocol.LOAD_PRESET_GROUP -> { group = GoProProtocol.GROUP_VIDEO; answer(channel, byteArrayOf(m[0], 0)) }
            id == GoProProtocol.SLEEP -> { answer(channel, byteArrayOf(m[0], 0)); up = false }
            else -> answer(channel, byteArrayOf(m[0], 2))
        }
    }

    private fun value(s: GoProStatus): ByteArray {
        val (v, length) = when (s) {
            GoProStatus.RECORDING -> (if (recording) 1L else 0L) to 1
            GoProStatus.SECONDS -> (if (recording) (System.currentTimeMillis() - since) / 1000 else 0L) to 4
            // Like the GoPro Max: busy as long as it records
            GoProStatus.BUSY -> (if (recording) 1L else 0L) to 1
            GoProStatus.CARD -> (if (cardReady) card.toLong() else 0xFF) to 1
            GoProStatus.SECONDS_LEFT -> 7200L to 4
            GoProStatus.BATTERY -> 78L to 1
            GoProStatus.READY -> 1L to 1
            GoProStatus.GROUP -> group to 4
            else -> 0L to 1
        }
        return byteArrayOf(s.id.toByte(), length.toByte()) + ByteArray(length) { (v shr (8 * (length - 1 - it))).toByte() }
    }

    private fun answer(channel: GoProChannel, m: ByteArray) { for (p in GoProProtocol.packets(m)) incoming.offer(GoProPacket(channel, p)) }

    private companion object {
        fun field(s: String) = byteArrayOf(s.length.toByte()) + s.encodeToByteArray()
        /** Invented serial number and WiFi name. */
        val REST = field("DEMO Black") + field("0x05") + field("H00.01.02.03.04") + field("C0000000000000") + field("GP00000000") + field("000000000000")
    }
}
