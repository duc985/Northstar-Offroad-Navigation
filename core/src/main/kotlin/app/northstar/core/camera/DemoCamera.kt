package app.northstar.core.camera

import java.util.concurrent.LinkedBlockingQueue

/**
 * An imitated camera for the unit tests and the test app's debug build, behaving as the open-source projects describe the real ones: the X5
 * answers at once, the Ace Pro 2 stays silent until it was confirmed on its screen ([needsPermission]). Proves the
 * logic, not that a real camera behaves like this.
 */
class DemoCamera(
    private val needsPermission: Boolean = false,
    private val battery: Int? = 78,
    /** Size of the pieces the camera sends. */
    private val pieces: Int = 20,
    /** False: the owner doesn't confirm on the camera. */
    private val confirms: Boolean = true,
    /** Says OK to START but doesn't record (e.g. no memory card). */
    private val onlySaysOk: Boolean = false,
) : CameraLink {
    override val incoming = LinkedBlockingQueue<ByteArray>()
    @Volatile override var up = true
    @Volatile var recording = false
        private set
    var permitted = !needsPermission
        private set
    val commands = mutableListOf<Int>()
    private val reader = CameraFrameReader()
    private var since = 0L

    override fun write(frame: ByteArray): Boolean {
        if (!up) return false
        for (f in reader.feed(frame)) when (f) {
            CameraFrame.Sync -> answer(CameraProtocol.sync())
            is CameraFrame.Message -> message(f)
            else -> {}
        }
        return true
    }

    /** The record button on the camera. */
    fun press() {
        recording = !recording
        since = System.currentTimeMillis()
        if (permitted) answer(CameraProtocol.message(CameraProtocol.NOTIFY_CAPTURE_STATUS, 4426495, status(), flags = 0xF4))
    }

    private fun message(m: CameraFrame.Message) {
        commands += m.code
        when (m.code) {
            CameraProtocol.CHECK_AUTHORIZATION -> ok(m, byteArrayOf(0x08, if (permitted) 1 else 2))
            CameraProtocol.REQUEST_AUTHORIZATION -> { if (confirms) permitted = true; ok(m) }
            else -> if (!permitted) return else when (m.code) {
                CameraProtocol.START_CAPTURE -> { ok(m); if (!recording && !onlySaysOk) press() }
                CameraProtocol.STOP_CAPTURE -> {
                    val name = "./DCIM/Camera01/VID_20261009_144131_00_054.insv".toByteArray()
                    ok(m, byteArrayOf(0x0A, (name.size + 2).toByte(), 0x0A, name.size.toByte()) + name)
                    if (recording) press()
                }
                CameraProtocol.GET_CAPTURE_STATUS -> status().let { ok(m, byteArrayOf(0x0A, it.size.toByte()) + it) }
                CameraProtocol.GET_OPTIONS ->
                    if (battery == null) answer(CameraProtocol.message(400, m.seq))
                    else ok(m, byteArrayOf(0x08, 11, 0x12, 8, 0x5A, 6, 0x08, 0, 0x10, battery.toByte(), 0x18, 100))
                else -> answer(CameraProtocol.message(501, m.seq))
            }
        }
    }

    private fun status(): ByteArray {
        val s = if (recording) ((System.currentTimeMillis() - since) / 1000).coerceAtMost(127).toByte() else 0
        return byteArrayOf(0x08, if (recording) 1 else 0, 0x10, s)
    }

    private fun ok(m: CameraFrame.Message, body: ByteArray = ByteArray(0)) = answer(CameraProtocol.message(CameraProtocol.OK, m.seq, body))

    private fun answer(frame: ByteArray) { frame.toList().chunked(pieces).forEach { incoming.offer(it.toByteArray()) } }
}
