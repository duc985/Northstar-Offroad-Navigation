package app.northstar.core.gopro

import app.northstar.core.camera.CameraKeeper
import app.northstar.core.camera.CameraKeeper.Command
import app.northstar.core.camera.CameraPhase
import app.northstar.core.camera.CameraView
import org.junit.jupiter.api.AfterEach
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A GoPro behind the same [CameraKeeper] as the other cameras; the ones here behave like the GoPro Max of the field test. */
class GoProKeeperTest {
    private val seen = CopyOnWriteArrayList<CameraView>()
    private val log = CopyOnWriteArrayList<String>()
    private var keeper: CameraKeeper? = null
    private var thread: Thread? = null

    private fun start(radio: DemoGoProRadio, before: Boolean = false, keep: Boolean = false): CameraKeeper {
        val k = CameraKeeper(radio, "test", before, { log += it }, timeScale = 0.05) { seen += it }
        k.keep = keep
        keeper = k
        thread = Thread(k::run).apply { isDaemon = true; start() }
        return k
    }

    @AfterEach
    fun end() { keeper?.close(); thread?.join(5_000); assertFalse(thread?.isAlive == true, "the thread ends") }

    private fun waitFor(what: String, ms: Long = 8_000, done: () -> Boolean) {
        val end = System.nanoTime() + ms * 1_000_000
        while (!done()) { check(System.nanoTime() < end) { "never: $what, seen ${seen.map { it.phase }}\n${log.joinToString("\n")}" }; Thread.sleep(3) }
    }

    private fun max(cardMs: Long = 0) = DemoGoPro(max = true, cardMs = cardMs)
    private fun DemoGoPro.shutters() = synchronized(received) { received.filter { it.first == GoProChannel.COMMAND && it.second[0].toInt() == GoProProtocol.SET_SHUTTER }.map { it.second[2].toInt() } }

    @Test
    fun `asleep - woken, waits for its card, records, stops and is let go`() {
        val radio = DemoGoProRadio(max(cardMs = 150), wakeMs = 50)
        val k = start(radio)
        k.send(Command.START)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        assertTrue(radio.camera.recording); assertNotNull(k.view.sinceMs); assertNull(k.view.untried)
        Thread.sleep(300)
        assertTrue(k.view.connected, "held while recording")
        k.send(Command.STOP)
        waitFor("released") { k.view.phase == CameraPhase.READY && !k.view.connected }
        assertFalse(radio.camera.recording)
        assertEquals(78, k.view.battery); assertNull(k.view.sinceMs)
        assertEquals(listOf(1, 0), radio.camera.shutters(), "one start, one stop, none refused")
    }

    @Test
    fun `lost while recording - unknown, found again without a second start, stopped at once although it says busy`() {
        val radio = DemoGoProRadio(max(), awake = true)
        val k = start(radio)
        k.send(Command.START)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        radio.inReach = false
        waitFor("unknown") { k.view.phase == CameraPhase.UNKNOWN }
        assertFalse(k.view.away)
        radio.inReach = true
        val from = System.nanoTime()
        waitFor("recording again") { k.view.phase == CameraPhase.RECORDING }
        assertTrue(log.none { "still says it is busy" in it }, "busy is normal while recording")
        k.send(Command.STOP)
        waitFor("stopped") { !radio.camera.recording }
        assertEquals(listOf(1, 0), radio.camera.shutters())
        assertTrue(System.nanoTime() - from < 5_000_000_000)
    }

    @Test
    fun `the button on the camera counts too, and the clock starts anew`() {
        val radio = DemoGoProRadio(max(), awake = true)
        val k = start(radio, keep = true)
        waitFor("held") { k.view.connected }
        repeat(2) {
            radio.camera.press()
            waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
            val age = System.nanoTime() / 1_000_000 - k.view.sinceMs!!
            assertTrue(age in 0..900, "$age ms")
            Thread.sleep(1_200)
            radio.camera.press()
            waitFor("ready") { k.view.phase == CameraPhase.READY }
        }
        assertTrue(radio.camera.shutters().isEmpty())
    }

    @Test
    fun `falls asleep while kept ready - called again, never started`() {
        val radio = DemoGoProRadio(max(), awake = true, wakeMs = 20)
        val k = start(radio, keep = true)
        waitFor("held") { k.view.connected }
        radio.awake = false; radio.drop()
        waitFor("held again") { radio.opened == 2 && k.view.connected }
        assertFalse(radio.camera.recording); assertTrue(radio.camera.shutters().isEmpty())
    }

    @Test
    fun `recording when the app ended - asked without a command`() {
        val radio = DemoGoProRadio(max(), awake = true).apply { camera.press() }
        val k = start(radio, before = true)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        assertTrue(radio.camera.shutters().isEmpty())
    }

    @Test
    fun `no memory card - says so and doesn't try`() {
        val radio = DemoGoProRadio(DemoGoPro(max = true, card = 2), awake = true)
        val k = start(radio)
        k.send(Command.START)
        waitFor("not started") { k.view.phase == CameraPhase.NOT_STARTED }
        assertEquals("The camera does not record: no memory card.", k.view.note)
        assertTrue(radio.camera.shutters().isEmpty())
    }

    @Test
    fun `set to photos it is switched to video, timelapse is left alone`() {
        for ((group, switched) in listOf(GoProProtocol.GROUP_PHOTO to 1, GoProProtocol.GROUP_TIMELAPSE to 0)) {
            val radio = DemoGoProRadio(DemoGoPro(max = true, group = group), awake = true)
            val k = start(radio)
            k.send(Command.START)
            waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
            assertEquals(switched, synchronized(radio.camera.received) { radio.camera.received.count { it.second[0].toInt() == GoProProtocol.LOAD_PRESET_GROUP } })
            end()
        }
    }

    @Test
    fun `a model nobody has tried is named`() {
        val k = start(DemoGoProRadio(DemoGoPro(), awake = true))
        k.send(Command.GREET)
        waitFor("greeted") { k.view.battery == 78 && k.view.phase == CameraPhase.READY }
        assertEquals("DEMO Black", k.view.untried)
    }

    @Test
    fun `not there - away, and called off while waking`() {
        val radio = DemoGoProRadio(max(), awake = true, inReach = false)
        val k = start(radio)
        k.send(Command.START)
        waitFor("waking") { k.view.phase == CameraPhase.WAKING }
        waitFor("away") { k.view.away }
        k.send(Command.START)
        waitFor("tried again") { k.view.phase == CameraPhase.WAKING }
        k.send(Command.STOP)
        waitFor("ready") { k.view.phase == CameraPhase.READY }
        assertFalse(radio.camera.recording)
    }
}
