package app.northstar.core.gopro

import app.northstar.core.camera.Step
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoProTest {
    private fun hex(s: String) = s.split(' ').map { it.toInt(16).toByte() }.toByteArray()

    private fun session(c: DemoGoPro, log: MutableList<String> = mutableListOf()) =
        GoProSession(c, { synchronized(log) { log += it } }, timeScale = 0.05)

    private fun DemoGoPro.commands() = received.filter { it.first == GoProChannel.COMMAND }.map { GoProProtocol.hex(it.second) }

    // ---- messages. Expected bytes: made with GoPro's own open_gopro 0.22.0 (see tools/goprotest/README.md) ----

    @Test
    fun `messages match GoPro's own package`() {
        assertContentEquals(hex("20 03 01 01 01"), GoProProtocol.packets(GoProProtocol.shutter(true)).single())
        assertContentEquals(hex("20 03 01 01 00"), GoProProtocol.packets(GoProProtocol.shutter(false)).single())
        assertContentEquals(hex("20 03 5B 01 42"), GoProProtocol.packets(GoProProtocol.keepAlive()).single())
        assertContentEquals(hex("20 01 3C"), GoProProtocol.packets(GoProProtocol.hardwareInfo()).single())
        assertContentEquals(hex("20 01 05"), GoProProtocol.packets(GoProProtocol.sleep()).single())
        assertContentEquals(hex("20 04 3E 02 03 E8"), GoProProtocol.packets(GoProProtocol.videoMode()).single())
        assertContentEquals(hex("20 04 F1 69 08 02"), GoProProtocol.packets(GoProProtocol.control(true)).single())
        assertContentEquals(hex("20 04 F1 69 08 00"), GoProProtocol.packets(GoProProtocol.control(false)).single())
        assertContentEquals(hex("20 02 13 0A"), GoProProtocol.packets(GoProProtocol.getStatus(listOf(GoProStatus.RECORDING))).single())
        assertContentEquals(hex("20 02 53 0A"), GoProProtocol.packets(GoProProtocol.registerStatus(listOf(GoProStatus.RECORDING))).single())
        assertContentEquals(hex("20 0F 03 01 08 00 12 09 70 68 6F 6E 65 4E 61 6D 65"), GoProProtocol.packets(GoProProtocol.pairingFinished("phoneName")).single())
    }

    @Test
    fun `long messages are cut and put together again`() {
        for (size in listOf(1, 18, 19, 37, 38, 400, 5000)) {
            val m = ByteArray(size) { it.toByte() }
            val packets = GoProProtocol.packets(m)
            assertTrue(packets.all { it.size <= 20 })
            val a = GoProAssembler()
            for (p in packets.dropLast(1)) assertNull(a.feed(p))
            assertContentEquals(m, a.feed(packets.last()))
        }
        val numbered = GoProProtocol.packets(ByteArray(400)).drop(1).map { it[0].toInt() and 0xFF }
        assertEquals(listOf(0x80, 0x81), numbered.take(2))
        assertEquals(0x80, numbered[16]) // starts again after 0x8F
    }

    @Test
    fun `all three packet headers are read`() {
        assertContentEquals(hex("01 00"), GoProAssembler().feed(hex("02 01 00")))
        assertContentEquals(hex("01 00"), GoProAssembler().feed(hex("20 02 01 00")))
        assertContentEquals(hex("01 00"), GoProAssembler().feed(hex("40 00 02 01 00")))
        val a = GoProAssembler()
        assertNull(a.feed(hex("80 01"))) // a rest without a beginning
        assertNull(a.feed(hex("01 01 02"))) // more than announced
        assertContentEquals(hex("07"), a.feed(hex("01 07")))
    }

    @Test
    fun `status and hardware info are read`() {
        val v = GoProProtocol.statusValues(hex("0A 01 01 0D 04 00 00 01 2C FF 02 01 02 46 01 4E"))
        assertEquals(mapOf(GoProStatus.RECORDING to 1L, GoProStatus.SECONDS to 300L, GoProStatus.BATTERY to 78L), v)
        assertEquals(mapOf(GoProStatus.RECORDING to 0L), GoProProtocol.statusValues(hex("0A 01 00 0D 04 00")))
        val info = byteArrayOf(4, 0, 0, 0, 62) + byteArrayOf(12) + "HERO12 Black".toByteArray() + byteArrayOf(4) + "0x05".toByteArray() + byteArrayOf(15) + "H23.01.01.99.56".toByteArray()
        assertEquals(GoProInfo(62, "HERO12 Black", "H23.01.01.99.56"), GoProProtocol.info(info))
        assertNull(GoProProtocol.info(info.copyOf(20)))
    }

    @Test
    fun `answers of a real GoPro Max are read`() { // firmware H19.03.02.06.00, report of 2026-12-31
        val waking = GoProProtocol.statusValues(hex("06 01 00 08 01 00 0A 01 00 0D 04 00 00 00 00 21 01 FF 23 04 00 00 E2 B8 46 01 56 52 01 01 55 01 00 60 04 00 00 03 E8"))
        assertEquals(86, GoProState(values = waking).battery)
        assertTrue(GoProState(values = waking).cardStarting)
        assertFalse(GoProState(values = waking + GoProProtocol.statusValues(hex("21 01 00"))).cardStarting)
        assertEquals(2, GoProProtocol.unsupported(GoProChannel.COMMAND, hex("F1 02"))?.status)
        assertNull(GoProProtocol.unsupported(GoProChannel.COMMAND, hex("01 02")))
        assertEquals(false, GoProProtocol.answer(GoProChannel.SETTING, hex("5B 01"))?.ok)
    }

    @Test
    fun `random input never breaks anything`() {
        val n = System.getProperty("fuzz.iterations")?.toIntOrNull() ?: 300
        val r = Random(13)
        val a = GoProAssembler()
        repeat(n * 10) {
            val b = r.nextBytes(r.nextInt(0, 40))
            a.feed(b)
            GoProProtocol.statusValues(b)
            GoProProtocol.info(b)
            for (c in GoProChannel.entries) { GoProProtocol.keyOf(c, b)?.let { k -> GoProProtocol.name(c, k) }; GoProProtocol.answer(c, b) }
        }
        val c = DemoGoPro()
        val s = session(c)
        repeat(n) { c.incoming.offer(GoProPacket(GoProChannel.entries.random(r), r.nextBytes(r.nextInt(0, 21)))) }
        assertTrue(s.hello())
    }

    // ---- the course of things, with an imitated camera ----

    @Test
    fun `hello, start and stop`() {
        val c = DemoGoPro()
        val log = mutableListOf<String>()
        val s = session(c, log)
        assertTrue(s.hello())
        assertEquals("DEMO Black", s.state.info?.model)
        assertEquals(78, s.state.battery)
        assertEquals(GoProChannel.NETWORK, c.received.first().first)
        assertTrue(s.registered)
        assertTrue(c.keepAlives > 0)
        assertTrue(s.start().ok)
        assertTrue(c.recording)
        assertTrue(s.stop().ok)
        assertFalse(c.recording)
        assertFalse(log.any { "43 30 30 30 30" in it || "C0000" in it }, "the serial number must not be in the log")
    }

    @Test
    fun `a starting camera gets its time`() {
        val c = DemoGoPro(startsMs = 700)
        assertTrue(session(c).hello())
        assertEquals(GoProChannel.NETWORK, c.received.last { it.first != GoProChannel.QUERY }.first) // pairing finished is told again
        assertFalse(session(DemoGoPro(startsMs = 60_000)).hello(waitMs = 3_000))
    }

    @Test
    fun `an OK without a recording is no success`() {
        val s = session(DemoGoPro(onlySaysOk = true))
        assertTrue(s.hello())
        val step = s.start()
        assertFalse(step.ok)
        assertTrue("it is idle" in step.detail, step.detail)
    }

    @Test
    fun `a refused start is tried once more in control, which is then given back`() {
        val c = DemoGoPro(menuOpen = true)
        val s = session(c)
        assertTrue(s.hello())
        assertTrue(s.start().ok)
        assertEquals(listOf("01 01 01", "01 01 01", "01 01 01", "01 01 01", "F1 69 08 02", "01 01 01", "F1 69 08 00"), c.commands().drop(1))
    }

    @Test
    fun `a camera that still reads its card is started once, when it is ready`() {
        for (reports in listOf(true, false)) {
            val c = DemoGoPro(cardMs = 200, max = true, reports = reports)
            val s = GoProSession(c, {}, timeScale = 0.2)
            assertTrue(s.hello())
            val step = s.start()
            assertTrue(step.ok, step.detail)
            if (reports) assertEquals(listOf("01 01 01"), c.commands().drop(1))
            assertTrue("control" !in step.detail, step.detail)
            assertEquals(false, s.state.keepAliveOk)
        }
    }

    @Test
    fun `an unknown message is answered at once`() {
        val c = DemoGoPro(max = true, menuOpen = true)
        val log = mutableListOf<String>()
        val s = session(c, log)
        assertTrue(s.hello())
        assertFalse(s.start().ok)
        assertFalse(log.any { "no answer to CONTROL" in it }, log.joinToString("\n"))
    }

    @Test
    fun `one unknown status does not hide the others`() {
        val s = session(DemoGoPro(unknownStatus = GoProStatus.CONTROL))
        assertTrue(s.hello())
        assertEquals(false, s.state.recording)
        assertEquals(78, s.state.battery)
        assertTrue(s.registered)
    }

    @Test
    fun `guided test runs through, with the button on the camera`() {
        val c = DemoGoPro(group = GoProProtocol.GROUP_PHOTO)
        lateinit var s: GoProSession
        s = GoProSession(c, {}, { if (it.prompt?.contains("press the record") == true && !c.recording || it.prompt?.contains("stop the recording") == true && c.recording) c.press() }, 0.05)
        assertTrue(s.hello())
        val steps = s.runTest {}
        assertTrue(steps.all { it.ok }, steps.joinToString("\n"))
        assertEquals(listOf("Read status", "Read battery", "Video mode", "Start", "Keeps recording", "Stop", "Notices a start on the camera", "Notices a stop on the camera"), steps.map { it.name })
        assertNull(s.state.prompt)
    }

    @Test
    fun `a camera that reports nothing by itself fails that step`() {
        val s = session(DemoGoPro(reports = false))
        assertTrue(s.hello())
        val last = s.runTest {}.last()
        assertEquals("Notices a start on the camera", last.name)
        assertFalse(last.ok)
    }

    @Test
    fun `no memory card ends the test before the start`() {
        val c = DemoGoPro(card = 2)
        val s = session(c)
        assertTrue(s.hello())
        assertEquals(Step("Memory card", false, "no memory card"), s.runTest {}.last())
        assertEquals(1, c.commands().size)
    }

    @Test
    fun `a card state nobody knows does not stop the test`() {
        for (state in listOf(4, 99, 255)) {
            val c = DemoGoPro(card = state, reports = false)
            val s = session(c)
            assertTrue(s.hello())
            val steps = s.runTest(recordMs = 100, manualMs = 100) {}
            assertTrue(steps.any { it.name == "Stop" && it.ok }, "$state: $steps")
            assertEquals(state == 255, steps.none { it.name == "Memory card" })
        }
    }

    @Test
    fun `a cancelled test stops its recording`() {
        val c = DemoGoPro()
        val s = session(c)
        assertTrue(s.hello())
        thread { while (!c.recording) Thread.sleep(5); s.cancel() }
        s.runTest(recordMs = 100_000) {}
        assertFalse(c.recording)
    }

    @Test
    fun `record once leaves a running recording alone and stops its own`() {
        val c = DemoGoPro()
        val s = session(c)
        assertTrue(s.hello())
        val steps = mutableListOf<Step>()
        s.recordOnce(1_000, { 1234 }) { steps += it }
        assertTrue(steps.all { it.ok })
        assertTrue("1.2 s after the tap" in steps[0].detail)
        assertFalse(c.recording)
        c.press()
        s.recordOnce(1_000, { 0 }) { steps += it }
        assertTrue(c.recording)
        assertFalse(steps.last().ok)
    }

    @Test
    fun `a lost connection ends everything`() {
        val c = DemoGoPro()
        val s = session(c)
        assertTrue(s.hello())
        assertTrue(s.sleep().ok)
        assertFalse(c.up)
        assertFalse(s.start().ok)
        assertNotNull(s.runTest {}.find { it.name == "Connection" })
    }
}
