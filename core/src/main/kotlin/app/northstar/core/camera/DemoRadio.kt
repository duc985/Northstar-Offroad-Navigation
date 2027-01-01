package app.northstar.core.camera

/** Finds an imitated camera like Bluetooth finds a real one: it sleeps, wakes up slowly or is not there. */
abstract class DemoReach(
    /** False: only shows itself after the wake signal and [wakeMs]. */
    @Volatile var awake: Boolean,
    private val wakeMs: Long,
    @Volatile var inReach: Boolean,
) : CameraRadio {
    @Volatile var calls = 0; private set
    @Volatile var opened = 0; protected set

    override fun find(wake: Boolean, ms: Long, wanted: () -> Boolean): Boolean {
        if (wake) calls++
        val end = System.nanoTime() + ms * 1_000_000
        val shown = System.nanoTime() + (if (awake) 0 else wakeMs) * 1_000_000
        while (wanted() && System.nanoTime() < end) {
            if (inReach && (awake || wake) && System.nanoTime() >= shown) { awake = true; return true }
            Thread.sleep(5)
        }
        return false
    }
}

/** Reaches a [DemoCamera], which answers or stays silent. */
class DemoRadio(val camera: DemoCamera = DemoCamera(), awake: Boolean = false, wakeMs: Long = 6_000, inReach: Boolean = true) :
    DemoReach(awake, wakeMs, inReach) {
    @Volatile private var link: Link? = null

    /** A connection of its own each time, as with Bluetooth. */
    private inner class Link : CameraLink {
        override val incoming get() = camera.incoming
        @Volatile var open = true
        override val up get() = open && camera.up && inReach
        override fun write(frame: ByteArray) = up && camera.write(frame)
    }

    override fun open(need: TalkNeeds): CameraTalk? {
        if (!inReach) return null
        opened++
        camera.incoming.clear()
        return insta360Talk(Link().also { link = it }, need)
    }

    override fun close() { link?.open = false; link = null }

    /** The connection breaks; the camera goes on with what it does. */
    fun drop() { link?.open = false }
}
