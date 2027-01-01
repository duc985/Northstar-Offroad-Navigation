package app.northstar.core.obd

import java.io.IOException
import java.util.TreeMap
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The whole way from the adapter's bytes to the values on the dashboard, with a made-up bike and a clock that runs by itself. */
class ObdReaderTest {
    private class Ride(val bike: SimulatedBike = SimulatedBike(), setUp: SimulatedAdapter.() -> Unit = {}) : ObdClock {
        private var time = 0L
        private val plan = TreeMap<Long, () -> Unit>()
        val adapter = SimulatedAdapter(bike) { time }.apply(setUp)
        val monitor = DtcMonitor()
        /** Second → what was shown from then on. */
        val shown = TreeMap<Long, ObdValues>()
        val lamp = TreeMap<Long, List<String>>()
        val cleared = mutableListOf<Boolean>()
        private var clear = false
        private var end = 0L
        var opened = false
        /** When the connection ended, null = it held. */
        var lostAt: Long? = null

        override fun now() = time
        override fun sleep(ms: Long) {
            val to = time + ms
            while (plan.isNotEmpty() && plan.firstKey() <= to) { val (t, f) = plan.pollFirstEntry(); time = maxOf(time, t); f() }
            time = to + held; held = 0
        }

        fun at(second: Int, f: () -> Unit) = apply { plan[second * 1000L] = f }
        fun clear() { clear = true }
        /** Android gives the app no time for [ms]. */
        fun hold(ms: Long) { held += ms }
        private var held = 0L

        fun go(seconds: Int) = apply {
            end = time + seconds * 1000L
            val reader = ObdReader(adapter.input, adapter.output, monitor, this) { time < end }
            try {
                opened = reader.open()
                if (opened) reader.poll({ clear.also { clear = false } }, { cleared += it }, {}) { shown[time] = it; lamp[time] = monitor.confirmed }
            } catch (_: IOException) { lostAt = time }
        }

        fun at(second: Double): ObdValues = shown.floorEntry((second * 1000).toLong())?.value ?: ObdValues()
        fun lampAt(second: Int): List<String> = lamp.floorEntry(second * 1000L)?.value.orEmpty()
    }

    @Test
    fun `a ride from the cold start to too hot`() {
        val b = SimulatedBike(rpm = 0, coolantC = 12, volts = 12.6)
        val r = Ride(b)
        r.at(20) { b.rpm = 1_450; b.volts = 14.2 }.at(60) { b.coolantC = 59 }.at(100) { b.coolantC = 84; b.rpm = 6_200 }
            .at(140) { b.coolantC = 108; b.rpm = 9_750 }.at(180) { b.coolantC = 101; b.rpm = 1_300; b.volts = 11.9 }.at(220) { b.rpm = 0 }.go(240)
        assertTrue(r.opened); assertNull(r.lostAt)
        assertEquals(ObdValues(0, 12, 12.6), r.at(19.0))
        assertEquals(ObdValues(1_450, 12, 14.2), r.at(30.0))
        assertEquals(59, r.at(70.0).coolantC)
        assertEquals(ObdValues(6_200, 84, 14.2), r.at(110.0))
        assertEquals(ObdValues(9_750, 108, 14.2), r.at(150.0))
        assertEquals(ObdValues(1_300, 101, 11.9), r.at(190.0))
        assertEquals(0, r.at(230.0).rpm, "engine off, ignition on")
    }

    @Test
    fun `rpm follows within a second`() {
        val b = SimulatedBike(rpm = 1_300)
        val r = Ride(b)
        for (i in 10..100) r.at(i) { b.rpm = 1_000 + i * 50 }
        r.go(101)
        for (i in 12..100) assertEquals(1_000 + i * 50, r.at(i + 0.95).rpm, "second $i")
    }

    @Test
    fun `limits of the numbers`() {
        val b = SimulatedBike(rpm = 16_383, coolantC = -40, volts = 9.8)
        assertEquals(ObdValues(16_383, -40, 9.8), Ride(b).go(10).at(9.0))
        b.coolantC = 215; b.volts = 15.1
        assertEquals(ObdValues(16_383, 215, 15.1), Ride(b).go(10).at(9.0))
    }

    @Test
    fun `clones and old protocols`() {
        val want = ObdValues(1_300, 80, 14.1)
        assertEquals(want, Ride { knowsSingle = false }.go(20).at(19.0), "without the count of answers")
        assertEquals(want, Ride { banner = "OBDII v1.5" }.go(20).at(19.0))
        assertEquals(want, Ride(SimulatedBike(can = false)) { searchMs = 6_500; answerMs = 300 }.go(30).at(29.0), "slow search")
        assertEquals(want, Ride { onTheWay = { _, a -> a.replace(" ", "") } }.go(20).at(19.0), "no spaces")
        assertEquals(want, Ride { onTheWay = { q, a -> if (q.startsWith("AT")) a else "$q\r\n$a" } }.go(20).at(19.0), "echo stays on")
        assertFalse(Ride { banner = "HC-05 ready" }.go(20).opened, "not an OBD2 adapter")
    }

    // ---- nothing old may stay on the screen

    @Test
    fun `ignition off, the adapter stays on - rpm and coolant go, the voltage stays`() {
        val b = SimulatedBike(rpm = 4_000, coolantC = 107)
        val r = Ride(b).at(30) { b.ignition = false; b.volts = 12.7 }.go(60)
        assertEquals(107, r.at(29.0).coolantC)
        assertNull(r.at(36.0).rpm)
        assertNull(r.at(36.0).coolantC, "the coolant of an engine that no longer answers")
        assertEquals(12.7, r.at(59.0).volts)
    }

    @Test
    fun `ignition off and on again`() {
        val b = SimulatedBike(rpm = 4_000, coolantC = 95)
        val r = Ride(b).at(30) { b.ignition = false }.at(60) { b.ignition = true; b.rpm = 1_400; b.coolantC = 70 }.go(80)
        assertEquals(ObdValues(1_400, 70, 14.1), r.at(70.0)); assertNull(r.lostAt)
    }

    @Test
    fun `app first, ignition later - the values come without a new connection`() {
        for (search in listOf(1_000L, 3_000L, 6_500L)) {
            val b = SimulatedBike(ignition = false, volts = 12.6)
            val r = Ride(b) { searchMs = search }.at(40) { b.ignition = true; b.volts = 14.1 }.go(80)
            assertEquals(ObdValues(1_300, 80, 14.1), r.at(70.0), "search $search ms")
            assertNull(r.at(39.0).rpm)
            assertEquals(12.6, r.at(35.0).volts, "voltage before, search $search ms")
        }
    }

    @Test
    fun `the adapter hangs - the values go and the connection is given up`() {
        val r = Ride().apply { at(30) { adapter.silent = true } }.go(90)
        assertEquals(1_300, r.at(29.0).rpm)
        val lost = assertNotNull(r.lostAt, "still waiting for an adapter that says nothing")
        assertTrue(lost <= 45_000, "given up after ${lost / 1000} s")
    }

    @Test
    fun `the connection breaks`() {
        val lost = Ride().apply { at(30) { adapter.linkUp = false } }.go(90).lostAt
        assertTrue(assertNotNull(lost) < 31_000)
    }

    @Test
    fun `single lost answers don't make the values flicker`() {
        var n = 0
        val r = Ride { onTheWay = { q, a -> if (q.startsWith("AT") || n++ % 4 != 0) a else "NO DATA\r\r>" } }.go(200)
        for (t in 12..199) assertEquals(ObdValues(1_300, 80, 14.1), r.at(t.toDouble()), "second $t")
    }

    @Test
    fun `the app held up for seconds - the values stay`() {
        val r = Ride()
        for (s in 10..90 step 2) r.at(s) { r.hold(1_900) }
        r.go(100)
        assertNull(r.lostAt)
        for (t in 12..99) assertEquals(ObdValues(1_300, 80, 14.1), r.at(t.toDouble()), "second $t")
    }

    @Test
    fun `noise without an end does not hold anything up`() {
        val r = Ride { onTheWay = { q, a -> if (q.startsWith("010C")) "BUS BUSY ".repeat(1_000) else a } }.go(60)
        assertNull(r.at(50.0).rpm); assertEquals(14.1, r.at(50.0).volts)
    }

    @Test
    fun `broken bytes never become a wrong value or an exception`() {
        repeat(40) { seed ->
            val rnd = Random(seed)
            val r = Ride(SimulatedBike(rpm = 2_000)) {
                // Cut off anywhere, or nothing but noise
                onTheWay = { _, a -> when (rnd.nextInt(4)) { 0 -> a.take(rnd.nextInt(a.length)); 1 -> "BUFFER FULL\r\r>"; 2 -> "<DATA ERROR\r>"; else -> a } }
            }.go(120)
            for (v in r.shown.values) {
                assertTrue(v.rpm in listOf(null, 2_000), "$seed: $v"); assertTrue(v.coolantC in listOf(null, 80), "$seed: $v"); assertTrue(v.volts in listOf(null, 14.1), "$seed: $v")
            }
        }
    }

    // ---- the engine light

    @Test
    fun `the light comes on after two sightings and lists every code`() {
        for (can in listOf(true, false)) for (codes in listOf(listOf("P0301"), listOf("P0301", "P0171", "C0300", "U0121"), listOf("P0101", "P0102", "P0103", "P0104", "P0105", "P1234", "B1234"))) {
            val r = Ride(SimulatedBike(codes = codes, can = can)).go(260)
            assertEquals(emptyList(), r.lampAt(150), "seen once")
            assertEquals(codes, r.lampAt(240), "can=$can")
        }
    }

    @Test
    fun `no fault, no light - and a fault that is gone goes out`() {
        val b = SimulatedBike()
        assertTrue(Ride(b).go(2_000).lamp.values.all { it.isEmpty() })
        assertFalse(Ride(b).go(110).monitor.checked, "not read yet is not the same as no fault"); assertTrue(Ride(b).go(130).monitor.checked)
        b.codes = listOf("P0562")
        val r = Ride(b).at(300) { b.codes = emptyList() }.go(900)
        assertEquals(listOf("P0562"), r.lampAt(290)); assertEquals(emptyList(), r.lampAt(890))
    }

    @Test
    fun `engine switched off at any second - the light stays on`() {
        for (off in 200..420) {
            val b = SimulatedBike(codes = listOf("P0301"))
            val r = Ride(b).at(off) { b.ignition = false }.go(off + 40)
            assertEquals(listOf("P0301"), r.lampAt(off + 39), "ignition off after $off s")
        }
    }

    @Test
    fun `clearing - refused while the engine runs, done with the engine off`() {
        val b = SimulatedBike(codes = listOf("P0301"))
        val r = Ride(b)
        r.at(250) { r.clear() }.at(260) { b.rpm = 0 }.at(270) { r.clear() }.go(300)
        assertEquals(listOf(false, true), r.cleared)
        assertEquals(listOf("P0301"), r.lampAt(265)); assertEquals(emptyList(), r.lampAt(290))
        assertEquals(emptyList(), b.codes)
    }

    @Test
    fun `fault codes are never asked for before the engine has run two minutes`() {
        val b = SimulatedBike(rpm = 0, codes = listOf("P0301"))
        assertFalse("03" in Ride(b).go(900).adapter.asked, "ignition only")
        b.rpm = 1_300
        assertFalse("03" in Ride(b).go(115).adapter.asked)
    }
}
