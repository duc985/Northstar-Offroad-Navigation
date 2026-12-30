package app.northstar.core.camera

/** Reaches a [DemoCamera] like Bluetooth reaches a real one: it sleeps, wakes up slowly, answers or stays silent. */
class DemoRadio(
    val camera: DemoCamera = DemoCamera(),
    /** False: only shows itself after the wake signal and [wakeMs]. */
    @Volatile var awake: Boolean = false,
    private val wakeMs: Long = 6_000,
    @Volatile var inReach: Boolean = true,
) : CameraRadio {
    @Volatile var calls = 0; private set
    @Volatile var opened = 0; private set
    @Volatile private var link: Link? = null

    /** A connection of its own each time, as with Bluetooth. */
    private inner class Link : CameraLink {
        override val incoming get() = camera.incoming
        @Volatile var open = true
        override val up get() = open && camera.up && inReach
        override fun write(frame: ByteArray) = up && camera.write(frame)
    }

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

    override fun open(): CameraLink? {
        if (!inReach) return null
        opened++
        camera.incoming.clear()
        return Link().also { link = it }
    }

    override fun close() { link?.open = false; link = null }

    /** The connection breaks; the camera goes on with what it does. */
    fun drop() { link?.open = false }
}
