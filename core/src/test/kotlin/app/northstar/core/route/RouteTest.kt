package app.northstar.core.route

import app.northstar.core.nav.Roundabout
import app.northstar.core.nav.RoundaboutHint
import app.northstar.core.nav.RoundaboutPass
import app.northstar.core.nav.TurnHint
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.TrackPoint
import app.northstar.core.json.Json
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteTest {
    // Synthetic positions (no real rides)
    private val ghAnswer = """
        {"paths":[{"distance":1234.5,"time":120000,
          "points":{"type":"LineString","coordinates":[[5.0,51.0],[5.001,51.0],[5.002,51.0],[5.002,51.001],[5.002,51.002]]},
          "instructions":[
            {"text":"Continue","sign":0,"interval":[0,2],"street_name":"Dorpsstraat","distance":140,"time":10000},
            {"text":"Turn left","sign":-2,"interval":[2,3],"street_name":"Kerkweg","distance":110,"time":9000},
            {"text":"Roundabout","sign":6,"interval":[3,4],"exit_number":2,"street_name":"","distance":110,"time":9000},
            {"text":"Arrive","sign":4,"interval":[4,4],"distance":0,"time":0}]}],
         "info":{"copyrights":["GraphHopper","OpenStreetMap contributors"],"took":5}}
    """.trimIndent()

    @Test
    fun `GraphHopper route is read with its instructions`() {
        val r = GraphHopperFormat.parseRoute(ghAnswer)
        assertEquals(5, r.points.size)
        assertEquals(120.0, r.durationS)
        assertEquals(listOf(Maneuver.CONTINUE, Maneuver.LEFT, Maneuver.ROUNDABOUT, Maneuver.ARRIVE), r.steps.map { it.maneuver })
        assertEquals("Kerkweg", r.steps[1].street)
        assertNull(r.steps[2].street)
        assertEquals(2, r.steps[2].exit)
        assertEquals(4, r.steps.last().pointIndex)
    }

    @Test
    fun `GraphHopper's other routes come after the best one`() {
        val path = ghAnswer.substringAfter("\"paths\":[").substringBeforeLast("],\n").trim()
        val two = GraphHopperFormat.parseRoutes("{\"paths\":[$path,$path]}")
        assertEquals(2, two.size); assertEquals(5, two[1].points.size)
        assertEquals(1, GraphHopperFormat.parseRoutes("{\"paths\":[$path]}").size)
        assertFailsWith<RoutingException> { GraphHopperFormat.parseRoutes("{\"paths\":[]}") }
    }

    @Test
    fun `GraphHopper errors give the service's message`() {
        val e = assertFailsWith<RoutingException> { GraphHopperFormat.parseRoute("""{"message":"Cannot find point 0","hints":[]}""") }
        assertEquals("Cannot find point 0", e.message)
        assertEquals("Wrong key", GraphHopperFormat.errorMessage("""{"message":"Wrong key"}"""))
        assertNull(GraphHopperFormat.errorMessage("<html>"))
    }

    @Test
    fun `avoiding roads with a free GraphHopper key is told apart from other errors`() {
        assertTrue(GraphHopperFormat.needsPaidPlan("Free packages cannot use flexible mode"))
        assertFalse(GraphHopperFormat.needsPaidPlan("Cannot find point 0"))
        assertFalse(GraphHopperFormat.needsPaidPlan(null))
    }

    @Test
    fun `GraphHopper geocode hits become places`() {
        val hits = GraphHopperFormat.parseGeocode(
            """{"hits":[
              {"point":{"lat":51.6,"lng":5.3},"name":"Kerkweg","street":"Kerkweg","housenumber":"12","postcode":"1234 AB","city":"Dorp","country":"Nederland","osm_value":"house"},
              {"point":{"lat":51.7,"lng":5.4},"name":"Dorp","country":"Nederland","osm_value":"town"},
              {"point":{"lat":99,"lng":5.4},"name":"broken"},
              {"name":"no point"}],"locale":"de"}""",
        )
        assertEquals(2, hits.size)
        assertEquals("Kerkweg 12", hits[0].name)
        assertEquals("1234 AB, Dorp, Nederland", hits[0].kind)
        assertEquals("Dorp", hits[1].name)
        assertEquals("Nederland", hits[1].kind)
    }

    @Test
    fun `BRouter GeoJSON with voice hints`() {
        val answer = """
            {"type":"FeatureCollection","features":[{"type":"Feature",
              "properties":{"creator":"BRouter-1.7","name":"brouter_0","track-length":"400","total-time":"60",
                "voicehints":[[1,2,0,100.0,-88],[2,13,3,150.0,30],[3,9,0,50.0,10]]},
              "geometry":{"type":"LineString","coordinates":[[5.0,51.0,12.5],[5.001,51.0,13.0],[5.002,51.0],[5.002,51.001],[5.002,51.002]]}}]}
        """.trimIndent()
        val r = BRouterFormat.parse(answer)
        assertEquals(5, r.points.size)
        assertEquals(12.5, r.points[0].ele)
        assertEquals(60.0, r.durationS)
        assertEquals(listOf(Maneuver.LEFT, Maneuver.ROUNDABOUT, Maneuver.KEEP_RIGHT, Maneuver.ARRIVE), r.steps.map { it.maneuver })
        assertEquals(3, r.steps[1].exit)
    }

    @Test
    fun `BRouter plain text answer is an error`() {
        val e = assertFailsWith<RoutingException> { BRouterFormat.parse("datafile E5_N50.rd5 not found") }
        assertTrue(e.message!!.contains("E5_N50"))
        assertTrue(e.message!!.contains("missing"))
        assertTrue(BRouterFormat.errorText("from-position not mapped in existing datafile").contains("your position"))
        assertTrue(BRouterFormat.errorText("to-position not mapped in existing datafile").contains("destination"))
        // Out of time or memory: the rider is sent to the online router
        for (t in listOf("pass1 timeout after 60 seconds", "memory limit reached", "operation killed by thread-priority-watchdog after 3 seconds")) {
            val far = BRouterFormat.error(t)
            assertTrue(far.tooFar && far.message!!.contains("use Online"), t)
        }
        assertTrue(!BRouterFormat.error("no track found").tooFar)
        assertEquals("The destination is in the closed stretch", BRouterFormat.errorText("last wpt in restricted area "))
        assertEquals("Your position is in the closed stretch", BRouterFormat.errorText("a wpt in restricted area "))
        assertEquals("BRouter: something else", BRouterFormat.errorText("something else"))
        val empty = assertFailsWith<RoutingException> { BRouterFormat.parse("""{"type":"FeatureCollection","features":[]}""") }
        assertTrue(empty.message!!.contains("profile"))
    }

    @Test
    fun `guidance gives the next two steps and their distances`() {
        val g = RouteGuidance(GraphHopperFormat.parseRoute(ghAnswer))
        fun turn(m: Double, then: Boolean = false) = g.hints(m, emptyList())?.let { if (then) it.then else it.next } as TurnHint?
        // At the start: the "continue" at the start is skipped, next is the left turn at point 2 (~140 m)
        val a = assertNotNull(turn(0.0))
        assertEquals(Maneuver.LEFT, a.step.maneuver)
        assertEquals(140.0, a.distanceM, 2.0)
        assertEquals(Maneuver.ROUNDABOUT, turn(0.0, then = true)?.step?.maneuver)
        assertEquals(turn(160.0)!!.distanceM + 160.0 - 140.0, turn(0.0, then = true)!!.distanceM, 4.0)
        // Just past the turn (within 15 m) it stays, then the roundabout comes
        assertEquals(Maneuver.LEFT, turn(145.0)?.step?.maneuver)
        assertEquals(Maneuver.ROUNDABOUT, turn(160.0)?.step?.maneuver)
        assertEquals(Maneuver.ARRIVE, turn(g.lengthM - 50)?.step?.maneuver)
        assertNull(turn(g.lengthM - 50, then = true))
        assertNull(g.hints(g.lengthM + 100, emptyList()))
    }

    /** 2 km straight on with a point every 5 m; [steps]: where and what. */
    private fun straight(vararg steps: Triple<Int, Maneuver, Int?>) =
        RouteGuidance(Route((0..400).map { TrackPoint(10 + it * 5 / 111_195.0, -30.0, null) }, steps.map { RouteStep(it.first / 5, it.second, "road ${it.first}", it.third) }))

    @Test
    fun `a roundabout the router splits up is one hint`() {
        val ring = Roundabout(10.0, -30.0, 15.0, false, emptyList())
        val pass = RoundaboutPass(ring, 500.0, 550.0, 1, 180.0, 0.0)
        val g = straight(Triple(480, Maneuver.SLIGHT_RIGHT, null), Triple(495, Maneuver.ROUNDABOUT, 3), Triple(550, Maneuver.RIGHT, null), Triple(900, Maneuver.LEFT, null))
        val h = assertNotNull(g.hints(300.0, listOf(pass)))
        val r = h.next as RoundaboutHint
        assertEquals(3, r.exit, "the router's number"); assertEquals(200.0, r.distanceM, 1.0); assertEquals("road 550", r.street)
        assertEquals(Maneuver.LEFT, (h.then as TurnHint).step.maneuver); assertEquals(400.0, h.then!!.distanceM, 1.0)
        // Riding around it, then just behind it: nothing left over
        assertEquals(0.0, g.hints(520.0, listOf(pass))!!.next.distanceM); assertEquals(380.0, g.hints(520.0, listOf(pass))!!.then!!.distanceM, 1.0)
        assertEquals(Maneuver.LEFT, (g.hints(551.0, listOf(pass))!!.next as TurnHint).step.maneuver)
        // The map doesn't know the roundabout: the router's own word for it, once
        val unknown = assertNotNull(g.hints(300.0, emptyList()))
        assertEquals(Maneuver.ROUNDABOUT, (unknown.next as TurnHint).step.maneuver); assertEquals(180.0, unknown.next.distanceM, 1.0)
        assertEquals(Maneuver.RIGHT, (unknown.then as TurnHint).step.maneuver)
    }

    @Test
    fun `a roundabout the router says nothing about is shown, two turns close together too`() {
        val pass = RoundaboutPass(Roundabout(10.0, -30.0, 15.0, false, emptyList()), 1000.0, 1050.0, 2, 180.0, 0.0)
        val g = straight(Triple(400, Maneuver.LEFT, null), Triple(420, Maneuver.RIGHT, null), Triple(1500, Maneuver.LEFT, null))
        val h = assertNotNull(g.hints(100.0, listOf(pass)))
        assertEquals(listOf(Maneuver.LEFT, Maneuver.RIGHT), listOf(h.next, h.then).map { (it as TurnHint).step.maneuver })
        assertEquals(20.0, h.then!!.distanceM, 1.0)
        val later = assertNotNull(g.hints(500.0, listOf(pass)))
        assertEquals(2, (later.next as RoundaboutHint).exit); assertEquals(500.0, (later.then as TurnHint).distanceM, 1.0)
    }

    @Test
    fun `reroute only after being off the route for a while, not too often`() {
        val gate = RerouteGate(offForMs = 5_000, minIntervalMs = 30_000)
        assertTrue(!gate.update(true, 0))
        assertTrue(!gate.update(true, 4_000))
        assertTrue(gate.update(true, 5_000))
        gate.routed(5_000)
        // Still off the new route: waits for the interval
        assertTrue(!gate.update(true, 6_000))
        assertTrue(!gate.update(true, 20_000))
        assertTrue(gate.update(true, 35_000))
        // Back on the route resets the timer
        gate.routed(35_000)
        assertTrue(!gate.update(false, 70_000))
        assertTrue(!gate.update(true, 71_000))
        assertTrue(gate.update(true, 76_000))
    }

    /** When a rider who never gets on the route again is routed again, in seconds after the first route. */
    private fun timesOffRoute(gate: RerouteGate, untilS: Int): List<Int> {
        gate.routed(0)
        return (1..untilS).filter { gate.update(true, it * 1000L).also { now -> if (now) gate.again(it * 1000L) } }
    }

    @Test
    fun `again and again off the route - longer pauses, never over two minutes`() {
        assertEquals(listOf(20, 40, 80, 160, 280, 400), timesOffRoute(RerouteGate(), 500))
        assertEquals(listOf(60, 120, 240, 360), timesOffRoute(RerouteGate(minIntervalMs = 60_000), 400), "online")
    }

    @Test
    fun `half a minute on the route makes the pause short again, a moment does not`() {
        for ((onS, pauseS) in listOf(5 to 120, 31 to 20)) {
            val gate = RerouteGate()
            timesOffRoute(gate, 160)
            gate.routed(161_000)
            for (s in 162..162 + onS) assertTrue(!gate.update(false, s * 1000L))
            val off = 163 + onS
            val next = (off..600).first { gate.update(true, it * 1000L) }
            assertEquals(maxOf(161 + pauseS, off + 6), next, "$onS s on the route")
        }
    }

    @Test
    fun `route GPX reads back with the same points`() {
        val r = Route(listOf(TrackPoint(51.0, 5.0, 10.0), TrackPoint(51.001, 5.001), TrackPoint(51.002, 5.0)), emptyList())
        val gpx = GpxParser.parse(RouteGpx.write(r, "Route → Café <A&B>").byteInputStream(), "x")
        assertEquals("Route → Café <A&B>", gpx.name)
        assertEquals(3, gpx.tracks.single().points.size)
        assertEquals(r.toTrack("x").lengthMeters, gpx.tracks.single().lengthMeters, 0.5)
    }

    @Test
    fun `json reader`() {
        assertEquals(mapOf("a" to listOf(1.0, -2.5e3, "x\"y", true, null)), Json.parse("""{"a":[1,-2.5e3,"x\"y",true,null]}"""))
        assertEquals("é", Json.parse("\"\\u00e9\""))
        for (bad in listOf("", "{", "[1,", "{\"a\" 1}", "[1]x", "\"abc", "tru", "{\"a\":01x}", "[" .repeat(100) + "]".repeat(100))) {
            assertFailsWith<IllegalArgumentException>(bad) { Json.parse(bad) }
        }
    }

    @Test
    fun `fuzz - broken answers never crash with anything but RoutingException or IllegalArgumentException`() {
        val n = System.getProperty("fuzz.iterations")?.toIntOrNull() ?: 300
        val rnd = Random(7)
        val seeds = listOf(ghAnswer, """{"type":"FeatureCollection","features":[{"properties":{"voicehints":[[1,2,0,1,1]]},"geometry":{"coordinates":[[5,51],[5.1,51.1]]}}]}""")
        repeat(n) {
            val s = StringBuilder(seeds[it % seeds.size])
            repeat(1 + rnd.nextInt(6)) {
                val i = rnd.nextInt(s.length)
                when (rnd.nextInt(3)) {
                    0 -> s.deleteCharAt(i)
                    1 -> s.insert(i, "{}[],:\"-1e999 ".random(rnd))
                    else -> s.setCharAt(i, "{}[],:\"0x ".random(rnd))
                }
            }
            for (parse in listOf<(String) -> Any>({ t -> GraphHopperFormat.parseRoute(t) }, { t -> BRouterFormat.parse(t) }, { t -> GraphHopperFormat.parseGeocode(t) })) {
                try { parse(s.toString()) } catch (_: RoutingException) {} catch (_: IllegalArgumentException) {}
            }
        }
    }
}
