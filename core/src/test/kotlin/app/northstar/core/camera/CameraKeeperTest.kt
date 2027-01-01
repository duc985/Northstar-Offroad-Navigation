package app.northstar.core.camera

import org.junit.jupiter.api.AfterEach
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CameraKeeperTest {
    private val seen = CopyOnWriteArrayList<CameraView>()
    private var keeper: CameraKeeper? = null
    private var thread: Thread? = null

    private fun start(radio: CameraRadio, before: Boolean = false, keep: Boolean = false): CameraKeeper {
        val k = CameraKeeper(radio, "test", before, timeScale = 0.02) { seen += it }
        k.keep = keep
        keeper = k
        thread = Thread(k::run).apply { isDaemon = true; start() }
        return k
    }

    @AfterEach
    fun end() { keeper?.close(); thread?.join(5_000); assertFalse(thread?.isAlive == true, "the thread ends") }

    private fun waitFor(what: String, ms: Long = 8_000, done: () -> Boolean) {
        val end = System.nanoTime() + ms * 1_000_000
        while (!done()) { check(System.nanoTime() < end) { "never: $what, seen ${seen.map { it.phase }}" }; Thread.sleep(3) }
    }

    private fun phases() = seen.map { it.phase }.fold(listOf<CameraPhase>()) { l, p -> if (l.lastOrNull() == p) l else l + p }

    @Test
    fun `a sleeping camera is woken, records, stops and is let go`() {
        val radio = DemoRadio(wakeMs = 50)
        val k = start(radio)
        k.send(CameraKeeper.Command.START)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        assertTrue(radio.camera.recording); assertNotNull(k.view.sinceMs)
        Thread.sleep(200)
        assertTrue(k.view.connected, "held while recording")
        k.send(CameraKeeper.Command.STOP)
        waitFor("released") { k.view.phase == CameraPhase.READY && !k.view.connected }
        assertFalse(radio.camera.recording)
        assertEquals(78, k.view.battery, "kept after the release"); assertNull(k.view.sinceMs)
        assertEquals(listOf(CameraPhase.READY, CameraPhase.WAKING, CameraPhase.STARTING, CameraPhase.RECORDING, CameraPhase.STOPPING, CameraPhase.READY), phases())
    }

    @Test
    fun `a connection lost while recording is unknown, not stopped, and comes back without a command`() {
        val radio = DemoRadio(awake = true)
        val k = start(radio)
        k.send(CameraKeeper.Command.START)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        val commands = radio.camera.commands.count { it == CameraProtocol.START_CAPTURE }
        radio.inReach = false
        waitFor("unknown") { k.view.phase == CameraPhase.UNKNOWN }
        assertNotNull(k.view.sinceMs)
        radio.inReach = true
        waitFor("recording again") { k.view.phase == CameraPhase.RECORDING }
        assertEquals(commands, radio.camera.commands.count { it == CameraProtocol.START_CAPTURE }, "no second start")
    }

    @Test
    fun `an error in the middle of a recording is unknown, not unreachable, and the camera is asked again`() {
        val radio = DemoRadio(awake = true)
        var broken = false
        val k = CameraKeeper(radio, "test", timeScale = 0.02) { v ->
            seen += v
            if (v.phase == CameraPhase.RECORDING && !broken) { broken = true; throw IllegalArgumentException("broken") }
        }
        keeper = k
        thread = Thread(k::run).apply { isDaemon = true; start() }
        k.send(CameraKeeper.Command.START)
        waitFor("recording again") { broken && phases().takeLast(2) == listOf(CameraPhase.UNKNOWN, CameraPhase.RECORDING) }
        assertTrue(CameraPhase.UNREACHABLE !in phases(), "${phases()}")
        assertTrue(radio.camera.recording)
    }

    @Test
    fun `stopped on the camera while the connection was lost`() {
        val radio = DemoRadio(awake = true)
        val k = start(radio)
        k.send(CameraKeeper.Command.START)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        radio.inReach = false
        waitFor("unknown") { k.view.phase == CameraPhase.UNKNOWN }
        radio.camera.press()
        radio.inReach = true
        waitFor("ready") { k.view.phase == CameraPhase.READY }
        assertFalse(radio.camera.recording)
    }

    @Test
    fun `a camera that is not there when it should start is away, until it is found again`() {
        val radio = DemoRadio(awake = true).apply { inReach = false }
        val k = start(radio)
        k.send(CameraKeeper.Command.START)
        waitFor("away") { k.view.away }
        assertEquals(CameraPhase.UNREACHABLE, k.view.phase)
        k.send(CameraKeeper.Command.START)
        waitFor("tried again") { k.view.phase == CameraPhase.WAKING }
        assertFalse(k.view.away, "not while it is looked for")
        waitFor("away again") { k.view.away }
        radio.inReach = true
        k.keep = true
        waitFor("found without a command") { k.view.phase == CameraPhase.READY && k.view.connected }
        assertFalse(k.view.away)
    }

    @Test
    fun `a camera lost while recording is never away, also after asking and starting in vain`() {
        val radio = DemoRadio(awake = true)
        val k = start(radio)
        k.send(CameraKeeper.Command.START)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        radio.inReach = false
        waitFor("unknown") { k.view.phase == CameraPhase.UNKNOWN }
        for (c in listOf(CameraKeeper.Command.CHECK, CameraKeeper.Command.START)) {
            seen.clear()
            k.send(c)
            waitFor("$c in vain") { seen.any { it.phase == CameraPhase.UNREACHABLE } }
        }
        assertTrue(seen.none { it.away })
    }

    @Test
    fun `Bluetooth switched off or a camera that shows itself is not away`() {
        val off = object : CameraRadio {
            override fun find(wake: Boolean, ms: Long, wanted: () -> Boolean): Boolean = error("Bluetooth is off")
            override fun open(need: TalkNeeds): CameraTalk? = null
            override fun close() = Unit
        }
        val near = object : CameraRadio {
            override fun find(wake: Boolean, ms: Long, wanted: () -> Boolean) = true
            override fun open(need: TalkNeeds): CameraTalk? = null
            override fun close() = Unit
        }
        for (radio in listOf(off, near)) {
            seen.clear()
            val k = start(radio)
            k.send(CameraKeeper.Command.START)
            waitFor("not reachable") { k.view.phase == CameraPhase.UNREACHABLE }
            assertFalse(k.view.away)
            end()
        }
    }

    @Test
    fun `the buttons on the camera count too`() {
        val radio = DemoRadio(awake = true)
        val k = start(radio, keep = true)
        waitFor("held") { k.view.connected }
        radio.camera.press()
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        radio.camera.press()
        waitFor("ready") { k.view.phase == CameraPhase.READY }
    }

    @Test
    fun `kept ready the camera stays connected, without the switch it is let go`() {
        val radio = DemoRadio(awake = true)
        val k = start(radio, keep = true)
        waitFor("held") { k.view.connected }
        Thread.sleep(400)
        assertTrue(k.view.connected); assertEquals(1, radio.opened); assertFalse(radio.camera.recording)
        k.keep = false
        waitFor("released") { !k.view.connected }
        Thread.sleep(300)
        assertEquals(1, radio.opened, "nothing goes on by itself")
        assertTrue(phases().all { it == CameraPhase.READY })
    }

    @Test
    fun `kept ready it is called again after it fell asleep`() {
        val radio = DemoRadio(awake = true, wakeMs = 20)
        val k = start(radio, keep = true)
        waitFor("held") { k.view.connected }
        radio.awake = false; radio.drop()
        waitFor("held again") { radio.opened == 2 && k.view.connected }
        assertFalse(radio.camera.recording)
    }

    @Test
    fun `connected but silent asks for a restart after several new connections`() {
        val radio = DemoRadio(DemoCamera(needsPermission = true, confirms = false), awake = true)
        val k = start(radio)
        k.send(CameraKeeper.Command.START)
        waitFor("silent") { k.view.phase == CameraPhase.SILENT }
        assertEquals(3, radio.opened); assertFalse(k.view.connected)
        assertFalse(CameraProtocol.REQUEST_AUTHORIZATION in radio.camera.commands, "no question on the camera's screen while riding")
    }

    @Test
    fun `out of reach`() {
        val k = start(DemoRadio(inReach = false))
        k.send(CameraKeeper.Command.START)
        waitFor("unreachable") { k.view.phase == CameraPhase.UNREACHABLE }
        k.send(CameraKeeper.Command.STOP)
        Thread.sleep(50)
        assertEquals(CameraPhase.UNREACHABLE, k.view.phase, "nothing to stop")
    }

    @Test
    fun `a full memory card is no recording`() {
        val k = start(DemoRadio(DemoCamera(onlySaysOk = true), awake = true))
        k.send(CameraKeeper.Command.START)
        waitFor("not started") { k.view.phase == CameraPhase.NOT_STARTED }
        waitFor("released") { !k.view.connected }
        assertEquals(CameraPhase.NOT_STARTED, k.view.phase, "stays in sight")
    }

    @Test
    fun `called off while waking`() {
        val radio = DemoRadio(wakeMs = 60_000)
        val k = start(radio)
        k.send(CameraKeeper.Command.START)
        waitFor("waking") { k.view.phase == CameraPhase.WAKING }
        k.send(CameraKeeper.Command.STOP)
        waitFor("ready") { k.view.phase == CameraPhase.READY }
        Thread.sleep(100)
        assertFalse(radio.camera.recording); assertEquals(0, radio.opened)
    }

    @Test
    fun `recording when the app ended - asked without waking it and without a command`() {
        val radio = DemoRadio(awake = true).apply { camera.press() }
        val k = start(radio, before = true)
        waitFor("recording") { k.view.phase == CameraPhase.RECORDING }
        assertEquals(0, radio.calls)
        assertFalse(CameraProtocol.START_CAPTURE in radio.camera.commands)
    }

    @Test
    fun `asked by the rider a lost camera that is gone is not reachable`() {
        val k = start(DemoRadio(inReach = false), before = true)
        k.send(CameraKeeper.Command.CHECK)
        waitFor("unreachable") { k.view.phase == CameraPhase.UNREACHABLE }
    }

    @Test
    fun `first connection asks the owner for permission`() {
        val radio = DemoRadio(DemoCamera(needsPermission = true), awake = true)
        val k = start(radio)
        k.send(CameraKeeper.Command.GREET)
        waitFor("greeted") { k.view.battery == 78 && k.view.phase == CameraPhase.READY }
        assertTrue(radio.camera.permitted); assertFalse(radio.camera.recording)
        assertTrue(seen.any { it.note?.contains("confirm") == true }); assertNull(k.view.note)
    }

    @Test
    fun `errors of Bluetooth end up on the tile, not in the app`() {
        val k = start(object : CameraRadio {
            override fun find(wake: Boolean, ms: Long, wanted: () -> Boolean) = error("Bluetooth is off")
            override fun open(need: TalkNeeds): CameraTalk? = null
            override fun close() = throw SecurityException("no permission")
        })
        k.send(CameraKeeper.Command.START)
        waitFor("unreachable") { k.view.phase == CameraPhase.UNREACHABLE }
        assertEquals("Bluetooth is off", k.view.note)
    }

    @Test
    fun `what one press of the remote does`() {
        fun plan(vararg p: CameraPhase) = RemotePlan.of(p.toList())
        assertEquals(RemotePlan.NOTHING, plan())
        assertEquals(RemotePlan.START, plan(CameraPhase.READY, CameraPhase.UNREACHABLE))
        assertEquals(RemotePlan.STOP, plan(CameraPhase.READY, CameraPhase.RECORDING), "one records: all stop")
        assertEquals(RemotePlan.STOP, plan(CameraPhase.WAKING, CameraPhase.UNKNOWN))
        assertEquals(RemotePlan.WAIT, plan(CameraPhase.WAKING, CameraPhase.READY))
    }

    @Test
    fun `message after a press of the remote`() {
        val r = CameraPhase.RECORDING
        assertEquals("2 cameras recording", CameraNews.of(RemotePlan.START, listOf("A" to r, "B" to r)))
        assertEquals("Camera recording", CameraNews.of(RemotePlan.START, listOf("A" to r)))
        assertNull(CameraNews.of(RemotePlan.START, listOf("A" to r, "B" to CameraPhase.WAKING)), "not decided yet")
        assertEquals("B: restart the camera", CameraNews.of(RemotePlan.START, listOf("A" to r, "B" to CameraPhase.SILENT)))
        assertEquals("2 cameras stopped", CameraNews.of(RemotePlan.STOP, listOf("A" to CameraPhase.READY, "B" to CameraPhase.READY)))
        assertNull(CameraNews.of(RemotePlan.STOP, listOf("A" to CameraPhase.READY, "B" to CameraPhase.STOPPING)))
    }

    @Test
    fun `paired cameras survive saving, nonsense is left out`() {
        val a = PairedCamera("Ace Pro 2 ABC123", "AA:BB:CC:DD:EE:01", "Helmet", true, 82)
        val b = PairedCamera("X5 DEF456", "AA:BB:CC:DD:EE:02", "X5", false, null)
        assertEquals(listOf(a, b), PairedCamera.parse(PairedCamera.store(listOf(a, b))))
        assertEquals("Hel met", PairedCamera.parse(PairedCamera.store(listOf(a.copy(label = "Hel met\n")))).single().label)
        assertEquals("Ace Pro 2", PairedCamera.labelFor("Ace Pro 2 ABC123")); assertEquals("X5", PairedCamera.labelFor("X5"))
        val g = PairedCamera("GoPro 1234", "AA:BB:CC:DD:EE:03", "GoPro", true, 60, CameraMaker.GOPRO)
        assertEquals(listOf(a, g), PairedCamera.parse(PairedCamera.store(listOf(a, g))))
        assertEquals(5, PairedCamera.store(listOf(a)).split('\t').size, "older versions still read an Insta360")
        assertTrue(PairedCamera.parse(PairedCamera.store(listOf(g)).replace("GOPRO", "ACME")).isEmpty(), "no guessing how to talk to it")
        assertEquals("GoPro", PairedCamera.labelFor("GoPro 1234"))
        assertTrue(PairedCamera.parse(null).isEmpty())
        assertTrue(PairedCamera.parse("a\tb\tc\t1\t5").isEmpty())
        val rnd = Random(7)
        repeat(3_000) {
            val t = CharArray(rnd.nextInt(120)) { "ABC0123:\t\n\u0000é1".let { s -> s[rnd.nextInt(s.length)] } }.concatToString()
            val parsed = PairedCamera.parse(if (it % 2 == 0) t else PairedCamera.store(listOf(a, b)).replaceRange(5, 9, t))
            assertTrue(parsed.size <= PairedCamera.MAX); assertEquals(parsed, PairedCamera.parse(PairedCamera.store(parsed)))
        }
    }

    @Test
    fun `the search tells who made a camera`() {
        assertEquals(CameraMaker.GOPRO, CameraMaker.of("GoPro 1234", goProService = true))
        assertEquals(CameraMaker.GOPRO, CameraMaker.of("Helmet", goProService = true), "renamed")
        assertNull(CameraMaker.of("GoPro Cam", goProService = false))
        assertEquals(CameraMaker.INSTA360, CameraMaker.of("GO 3S ABC123", goProService = false))
        assertEquals(CameraMaker.INSTA360, CameraMaker.of("Ace Pro 2 ABC123", goProService = false))
        assertNull(CameraMaker.of("Headphones", goProService = false))
    }

    @Test
    fun `no more than four searches in half a minute`() {
        val b = SearchBudget()
        repeat(4) { assertEquals(0, b.waitMs(1_000L * it)) }
        assertEquals(27_000, b.waitMs(4_000))
        assertEquals(27_500, b.waitMs(4_500))
        assertEquals(0, b.waitMs(100_000))
    }

    @Test
    fun `riding holds for five minutes after the last metres`() {
        val g = RidingGate()
        assertFalse(g.riding(0)); assertFalse(g.onSpeed(0.4, 1_000))
        assertTrue(g.onSpeed(8.0, 10_000)); assertTrue(g.onSpeed(0.0, 200_000)); assertFalse(g.onSpeed(0.0, 310_001))
    }

    @Test
    fun `time on the tile`() {
        assertEquals("0:07", recordingTime(7_400)); assertEquals("12:34", recordingTime(754_000)); assertEquals("1:02:03", recordingTime(3_723_000)); assertEquals("0:00", recordingTime(-5))
    }
}
