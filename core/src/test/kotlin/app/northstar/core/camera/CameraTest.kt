package app.northstar.core.camera

import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CameraTest {
    private fun hex(s: String) = s.split(' ').map { it.toInt(16).toByte() }.toByteArray()

    private fun session(c: DemoCamera, log: MutableList<String> = mutableListOf()) =
        CameraSession(c, "NORTHSTAR001", { synchronized(log) { log += it } }, timeScale = 0.05)

    // ---- frames, against traffic recorded from a real X5 (insta360-x5-toolkit, docs/x5-ble-protocol.md) ----

    @Test
    fun `frames match recorded traffic`() {
        assertContentEquals(hex("11 00 00 00 06 00 00 73 79 4E 63 65 4E 64 69 6E 53"), CameraProtocol.sync())
        assertContentEquals(hex("07 00 00 00 05 00 00"), CameraProtocol.keepAlive())
        assertContentEquals(hex("10 00 00 00 04 00 00 04 00 02 01 00 00 80 00 00"), CameraProtocol.message(CameraProtocol.START_CAPTURE, 1))
    }

    @Test
    fun `recorded answers are read`() {
        val name = "./DCIM/Camera01/VID_20261009_144131_00_054.insv".toByteArray()
        val stop = hex("42 00 00 00 04 00 00 C8 00 02 03 00 00 80 00 00 0A 30 0A 2E") + name.copyOf(46)
        val m = CameraFrameReader().feed(stop).single() as CameraFrame.Message
        assertEquals(CameraProtocol.OK, m.code)
        assertEquals(3, m.seq)
        assertEquals("VID_20261009_144131_00_054.ins", CameraProtocol.recordedFile(m.body))
        assertEquals(CaptureStatus(0, 0), CameraProtocol.captureStatus(hex("0A 06 08 00 10 00 50 00")))
        assertEquals(CaptureStatus(1, 0), CameraProtocol.captureStatus(hex("08 01 10 00 38 00")))
        assertEquals(CaptureStatus(0, 0), CameraProtocol.captureStatus(ByteArray(0)))
        assertNull(CameraProtocol.captureStatus(hex("0A 7F 01")))
    }

    @Test
    fun `answers of a real Ace Pro 2 are read`() { // firmware 2.0.51, report of 2026-12-29
        assertEquals(78, CameraProtocol.batteryPercent(hex("08 0B 12 08 5A 06 08 00 10 4E 20 00")))
        assertEquals(CaptureStatus(1, 7), CameraProtocol.captureStatus(hex("0A 06 08 01 10 07 50 00")))
        assertEquals(CaptureStatus(1, 6), CameraProtocol.captureStatus(hex("08 01 10 06 38 02")))
        assertFalse(CameraProtocol.captureStatus(hex("08 00 10 0A 38 00"))!!.recording) // idle, still with the last length
        val stop = hex("0A 2C 0A 2A 2F 44 43 49 4D 2F 43 61 6D 65 72 61 30 31 2F 56 49 44 5F 32 30 32 36 31 32 32 39 5F 31 31 33 38 32 39 5F 30 30 31 2E 6D 70 34")
        assertEquals("VID_20261229_113829_001.mp4", CameraProtocol.recordedFile(stop))
    }

    @Test
    fun `frames are put together from any pieces`() {
        val all = CameraProtocol.keepAlive() + CameraProtocol.message(200, 300, ByteArray(90) { 7 }) + CameraProtocol.sync()
        for (size in 1..all.size) {
            val r = CameraFrameReader()
            val got = all.toList().chunked(size).flatMap { r.feed(it.toByteArray()) }
            assertEquals(3, got.size, "pieces of $size")
            assertEquals(300, (got[1] as CameraFrame.Message).seq)
        }
        // A message split into two frames: the first without the "last" flag
        val r = CameraFrameReader()
        assertTrue(r.feed(CameraProtocol.message(200, 5, byteArrayOf(1), flags = 0)).isEmpty())
        assertContentEquals(byteArrayOf(1, 2), (r.feed(CameraProtocol.message(200, 5, byteArrayOf(2))).single() as CameraFrame.Message).body)
    }

    @Test
    fun `random bytes never break the reader`() {
        val rnd = Random(360)
        repeat(System.getProperty("fuzz.iterations", "300").toInt()) {
            val r = CameraFrameReader()
            repeat(20) {
                var b = rnd.nextBytes(rnd.nextInt(0, 60))
                if (rnd.nextBoolean()) b = CameraProtocol.message(rnd.nextInt(0x10000), rnd.nextInt(1 shl 24), b, rnd.nextInt(256))
                if (b.isNotEmpty() && rnd.nextInt(4) == 0) b[rnd.nextInt(b.size)] = rnd.nextInt().toByte()
                for (f in r.feed(b)) if (f is CameraFrame.Message) {
                    CameraProtocol.captureStatus(f.body); CameraProtocol.firstNumber(f.body); CameraProtocol.recordedFile(f.body)
                    CameraProtocol.batteryPercent(f.body)?.let { assertTrue(it in 0..100) }
                }
            }
            // Whatever came before: after a reset a good frame is read
            r.reset()
            assertEquals(1, r.feed(CameraProtocol.sync()).size)
        }
    }

    // ---- conversation with imitated cameras ----

    @Test
    fun `X5 records without asking for permission`() {
        val c = DemoCamera()
        val s = session(c)
        assertTrue(s.handshake())
        assertFalse(CameraProtocol.CHECK_AUTHORIZATION in c.commands)
        assertEquals(78, s.queryBattery())
        assertTrue(s.start().ok)
        assertTrue(c.recording)
        assertTrue(s.stop().ok)
        assertFalse(c.recording)
        assertEquals("VID_20261009_144131_00_054.insv", s.state.lastFile)
    }

    @Test
    fun `Ace Pro 2 is asked for permission`() {
        val c = DemoCamera(needsPermission = true)
        val s = session(c)
        assertTrue(s.handshake())
        assertTrue(c.permitted)
        assertTrue(s.start().ok)
        assertNull(s.state.prompt)
    }

    @Test
    fun `not confirmed on the camera ends without a connection`() {
        val s = session(DemoCamera(needsPermission = true, confirms = false))
        assertFalse(s.handshake())
        assertNull(s.state.prompt)
    }

    @Test
    fun `a silent camera is not asked when that is not wanted`() {
        val c = DemoCamera(needsPermission = true)
        assertFalse(session(c).handshake(mayAsk = false))
        assertFalse(CameraProtocol.CHECK_AUTHORIZATION in c.commands)
    }

    @Test
    fun `an OK without a recording is a failure`() {
        val s = session(DemoCamera(onlySaysOk = true))
        assertTrue(s.handshake())
        val step = s.start()
        assertFalse(step.ok)
        assertEquals("camera said OK, it is idle", step.detail)
    }

    @Test
    fun `guided test passes, also with the button on the camera`() {
        val c = DemoCamera()
        lateinit var s: CameraSession
        val asked = mutableListOf<String>()
        s = CameraSession(c, "X", {}, { st ->
            val p = st.prompt
            if (p != null && p !in asked) { asked += p; if ("on the camera" in p && p.startsWith("Now")) c.press() }
        }, timeScale = 0.05)
        assertTrue(s.handshake())
        val steps = s.runTest(recordMs = 2_000) {}
        assertEquals(7, steps.size, steps.toString())
        assertTrue(steps.all { it.ok }, steps.toString())
        assertFalse(c.recording)
    }

    @Test
    fun `missing battery does not stop the test`() {
        val c = DemoCamera(battery = null)
        val s = session(c)
        s.handshake()
        val steps = s.runTest(recordMs = 500, manualMs = 500) {}
        assertEquals(listOf("Read battery", "Notices a start on the camera"), steps.filter { !it.ok }.map { it.name })
    }

    @Test
    fun `a recording that was already running is left alone`() {
        val c = DemoCamera()
        c.press()
        val s = session(c)
        s.handshake()
        assertFalse(s.runTest {}.last().ok)
        assertTrue(c.recording)
        assertFalse(CameraProtocol.STOP_CAPTURE in c.commands)
    }

    @Test
    fun `cancelled test stops its recording`() {
        val c = DemoCamera()
        val s = session(c)
        s.handshake()
        val t = thread { while (!c.recording) Thread.sleep(5); Thread.sleep(100); s.cancel() }
        s.runTest(recordMs = 600_000) {}
        t.join()
        assertFalse(c.recording)
    }

    @Test
    fun `wake signal carries the end of the serial number`() {
        // instago3s-fpv-bridge, docs/PROTOCOL_CE82.md (serial number blanked there), without the company id 4C 00
        val documented = hex("02 15 09 4F 52 42 49 54 09 FF 0F 00 30 38 58 58 58 58 00 00 00 00 E4 01")
        assertContentEquals(documented, CameraProtocol.wakeData("GO 3S 08XXXX"))
        assertEquals(24, CameraProtocol.wakeData("Ace Pro 2 AB12CD")!!.size) // more does not fit into one advertisement
        for (name in listOf("", "X5", "Ace Pro 2", "X5 AB12C", "X5 AB12CDE", "X5 AB 2CD", "X5 ÄB12CD")) assertNull(CameraProtocol.wakeData(name), name)
    }

    @Test
    fun `woken camera records and stops`() {
        val c = DemoCamera()
        val s = session(c)
        assertTrue(s.handshake())
        val steps = mutableListOf<Step>()
        s.recordOnce(recordMs = 500, sinceTapMs = { 6_240 }) { steps += it }
        assertEquals(listOf("Start", "Stop"), steps.map { it.name })
        assertTrue(steps.all { it.ok })
        assertTrue("6.2 s after the tap" in steps[0].detail)
        assertFalse(c.recording)
        c.press() // already recording when it is asked for: not touched
        s.recordOnce(sinceTapMs = { 0 }) { steps += it }
        assertFalse(steps.last().ok)
        assertTrue(c.recording)
    }

    @Test
    fun `cancelled recording after waking is stopped`() {
        val c = DemoCamera()
        val s = session(c)
        s.handshake()
        val t = thread { while (!c.recording) Thread.sleep(5); Thread.sleep(100); s.cancel() }
        s.recordOnce(recordMs = 600_000, sinceTapMs = { 0 }) {}
        t.join()
        assertFalse(c.recording)
    }

    @Test
    fun `lost connection ends the test`() {
        val c = DemoCamera()
        val s = session(c)
        s.handshake()
        val t = thread { while (!c.recording) Thread.sleep(5); c.up = false }
        val steps = s.runTest(recordMs = 600_000) {}
        t.join()
        assertEquals("Connection", steps.last().name)
    }
}
