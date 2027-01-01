package app.northstar.core.camera

/**
 * The conversation with one connected camera, whoever made it: what [CameraKeeper] needs to know and to do. All functions
 * block and belong to the camera's thread; [cancel] may come from any.
 */
interface CameraTalk {
    /** The connection is still there. */
    val connected: Boolean
    /** What the camera has said about recording; null = nothing yet. */
    val status: CaptureStatus?
    /** Why it does not record, if it says so itself. */
    val trouble: String? get() = null
    /** Its model, if nobody has tried this kind with Northstar yet. */
    val untried: String? get() = null

    /** True when the camera answers questions. [mayAsk]: its owner may be asked to confirm on the camera. */
    fun handshake(mayAsk: Boolean = true): Boolean
    /** Asks now; null = no answer. */
    fun queryStatus(): CaptureStatus?
    fun queryBattery(): Int?
    /** Only OK once the camera itself says that it records. */
    fun start(): Step
    fun stop(): Step
    /** Works off what comes in for [ms] and keeps the connection alive. */
    fun pump(ms: Long)
    fun cancel()
    /** Ready again after a [cancel] that came too late. */
    fun resume()
}

/** What a conversation needs from its [CameraKeeper]. */
class TalkNeeds(
    /** What the camera remembers this device by (Insta360). */
    val authId: String,
    val log: (String) -> Unit,
    /** What the rider has to do now; null = nothing any more. */
    val onPrompt: (String?) -> Unit,
    /** Shorter waits in the tests. */
    val timeScale: Double,
    /** False = called off, connecting may end. */
    val wanted: () -> Boolean,
)

/** Insta360: the conversation over a connection that is up. */
fun insta360Talk(link: CameraLink, need: TalkNeeds): CameraTalk =
    CameraSession(link, need.authId, need.log, { need.onPrompt(it.prompt) }, need.timeScale)
