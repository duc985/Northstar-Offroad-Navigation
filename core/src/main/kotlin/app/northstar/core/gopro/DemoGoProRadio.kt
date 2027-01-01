package app.northstar.core.gopro

import app.northstar.core.camera.CameraTalk
import app.northstar.core.camera.DemoReach
import app.northstar.core.camera.TalkNeeds

/** Reaches a [DemoGoPro] like Bluetooth reaches a real one. */
class DemoGoProRadio(val camera: DemoGoPro = DemoGoPro(max = true, cardMs = 1_100), awake: Boolean = false, wakeMs: Long = 5_000, inReach: Boolean = true) :
    DemoReach(awake, wakeMs, inReach) {
    @Volatile private var link: Link? = null

    /** A connection of its own each time, as with Bluetooth. */
    private inner class Link : GoProLink {
        override val incoming get() = camera.incoming
        @Volatile var open = true
        override val up get() = open && camera.up && inReach
        override fun write(channel: GoProChannel, packet: ByteArray) = up && camera.write(channel, packet)
    }

    override fun open(need: TalkNeeds): CameraTalk? {
        if (!inReach) return null
        opened++
        camera.connected()
        return GoProTalk(Link().also { link = it }, need)
    }

    override fun close() { link?.open = false; link = null }

    /** The connection breaks; the camera goes on with what it does. */
    fun drop() { link?.open = false }
}
