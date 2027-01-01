package app.northstar.core.gopro

import app.northstar.core.camera.CameraTalk
import app.northstar.core.camera.CaptureStatus
import app.northstar.core.camera.Step
import app.northstar.core.camera.TalkNeeds

/** The GoPro side of Northstar's camera control: a [GoProSession] as [CameraTalk]. */
class GoProTalk(private val link: GoProLink, need: TalkNeeds) : CameraTalk {
    private val session = GoProSession(link, need.log, timeScale = need.timeScale)

    override val connected: Boolean get() = link.up
    override val status: CaptureStatus? get() = session.state.recording?.let { on ->
        CaptureStatus(if (on) 1 else 0, session.state.beganNs?.let { (System.nanoTime() - it) / 1_000_000_000 }?.toInt() ?: 0)
    }
    override var trouble: String? = null
        private set
    override val untried: String? get() = session.state.info?.takeIf { it.modelNumber !in TRIED }?.let { it.model.ifBlank { "GoPro" } }

    /** Never a question on the camera: pairing happens before, in Bluetooth itself. */
    override fun handshake(mayAsk: Boolean): Boolean = session.hello(HELLO_MS) && session.state.recording != null

    override fun queryStatus(): CaptureStatus? = if (session.recordingNow() == null) null else status

    override fun queryBattery(): Int? {
        // Registered: the camera has reported every change by itself
        if (!session.registered || session.state.battery == null) session.readStatus()
        return session.state.battery
    }

    override fun start(): Step {
        trouble = null
        // It would only take a picture. Timelapse stays as the rider has set it, that is a recording
        if (session.state.values[GoProStatus.GROUP] == GoProProtocol.GROUP_PHOTO) {
            val video = session.videoMode()
            if (!video.ok) { trouble = "The camera is set to photos. Switch it to video."; return video }
        }
        val s = if (session.state.cardUnusable) Step("Start", false, session.state.cardProblem.orEmpty()) else session.start()
        if (!s.ok) trouble = session.state.cardProblem?.let { "The camera does not record: $it." }
        return s
    }

    override fun stop(): Step = session.stop()
    override fun pump(ms: Long) = session.pump(ms)
    override fun cancel() = session.cancel()
    override fun resume() = session.resume()

    companion object {
        /** It answered within a second after waking up; the keeper connects anew three times before it says "restart camera". */
        private const val HELLO_MS = 15_000L
        /** Model numbers that have worked with a real camera: 51 = GoPro MAX. Anything else gets a note on its card. */
        val TRIED = setOf(51L)
    }
}
