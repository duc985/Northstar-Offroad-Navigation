package app.northstar.core.mesh

import app.northstar.core.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeshProtocolTest {

    @Test
    fun `my node info`() {
        val e = MeshProtocol.decodeFromRadio(MeshFrames.myInfo(0x12345678))
        assertEquals(MeshEvent.MyInfo(0x12345678), e)
    }

    @Test
    fun `node from the node list with name, position and battery`() {
        val e = assertIs<MeshEvent.Node>(MeshProtocol.decodeFromRadio(
            MeshFrames.nodeInfo(0xa3f9b2c1.toInt(), "Tom Rally", "TOM", GeoPoint(46.5, 13.25), battery = 77, lastHeardS = 1_800_000_000)))
        assertEquals(0xa3f9b2c1.toInt(), e.num)
        assertEquals(MeshUser("Tom Rally", "TOM"), e.user)
        assertEquals(46.5, e.position!!.point.lat, 1e-7)
        assertEquals(13.25, e.position!!.point.lon, 1e-7)
        assertEquals(77, e.battery)
        assertEquals(1_800_000_000L, e.lastHeardS)
        assertEquals("!a3f9b2c1", MeshProtocol.nodeId(e.num))
        assertEquals("b2c1", MeshProtocol.shortId(e.num))
    }

    @Test
    fun `position packet, also south and west`() {
        val e = assertIs<MeshEvent.PositionReport>(MeshProtocol.decodeFromRadio(MeshFrames.positionPacket(7, GeoPoint(-33.9, -70.65), altitude = -12)))
        assertEquals(7, e.head.from)
        assertEquals(-33.9, e.position.point.lat, 1e-7)
        assertEquals(-70.65, e.position.point.lon, 1e-7)
        assertEquals(-12, e.position.altitudeM)
    }

    @Test
    fun `position 0 0 means no fix`() {
        assertNull(MeshProtocol.decodeFromRadio(MeshFrames.positionPacket(7, null)))
    }

    @Test
    fun `text, telemetry and waypoint packets`() {
        val t = assertIs<MeshEvent.Text>(MeshProtocol.decodeFromRadio(MeshFrames.textPacket(9, QuickStatus.HELP.message())))
        assertEquals(QuickStatus.HELP, QuickStatus.of(t.text))
        val b = assertIs<MeshEvent.Battery>(MeshProtocol.decodeFromRadio(MeshFrames.telemetryPacket(9, 42)))
        assertEquals(42, b.percent)
        val w = assertIs<MeshEvent.WaypointReport>(MeshProtocol.decodeFromRadio(MeshFrames.waypointPacket(9, 5, GeoPoint(47.0, 11.0), "Meet")))
        assertEquals("Meet", w.waypoint.name)
        assertEquals(47.0, w.waypoint.point!!.lat, 1e-7)
    }

    @Test
    fun `what Northstar sends reads back as the same packet`() {
        // ToRadio.packet (field 1) and FromRadio.packet (field 2) hold the same MeshPacket – swap the outer field
        fun asReceived(toRadio: ByteArray): MeshEvent? {
            val inner = ProtoReader(toRadio).let { r -> r.tag(); r.bytes() }
            val withFrom = ProtoWriter().fixed32(1, 99).toByteArray() + inner
            return MeshProtocol.decodeFromRadio(ProtoWriter().bytes(2, withFrom).toByteArray())
        }
        val t = assertIs<MeshEvent.Text>(asReceived(MeshProtocol.text(QuickStatus.MEET.message())))
        assertEquals(MeshProtocol.BROADCAST, t.head.to)
        assertEquals(QuickStatus.MEET, QuickStatus.of(t.text))
        val p = assertIs<MeshEvent.PositionReport>(asReceived(MeshProtocol.position(GeoPoint(46.1234567, 14.7654321), 512.0, 1_800_000_000)))
        assertEquals(46.1234567, p.position.point.lat, 1e-7)
        assertEquals(14.7654321, p.position.point.lon, 1e-7)
        assertEquals(512, p.position.altitudeM)
        val w = assertIs<MeshEvent.WaypointReport>(asReceived(MeshProtocol.waypoint(3, GeoPoint(46.0, 14.0), "Meeting point", "Tom", 1_800_003_600)))
        assertEquals(3, w.waypoint.id)
        assertEquals(1_800_003_600L, w.waypoint.expireS)
    }

    @Test
    fun `search nearby asks for an answer`() {
        fun wantsResponse(toRadio: ByteArray): Boolean {
            val mp = ProtoReader(toRadio).let { r -> r.tag(); r.message() }
            while (!mp.atEnd) {
                val (f, w) = mp.tag()
                if (f != 4) { mp.skip(w); continue }
                val d = mp.message()
                while (!d.atEnd) { val (df, dw) = d.tag(); if (df == 3) return d.varint() == 1L else d.skip(dw) }
            }
            return false
        }
        assertTrue(wantsResponse(MeshProtocol.requestPositions(GeoPoint(46.0, 14.0), null, 1_800_000_000)))
        assertTrue(wantsResponse(MeshProtocol.requestPositions(null, null, 0)))
        assertTrue(wantsResponse(MeshProtocol.requestNodeInfo(5, MeshUser("Mathias", "MS"))))
        assertTrue(!wantsResponse(MeshProtocol.text("hi")))
    }

    @Test
    fun `own node name is remembered, not shown as rider`() {
        val ride = GroupRide { 1_800_000_000_000L }
        ride.onEvent(MeshProtocol.decodeFromRadio(MeshFrames.myInfo(5))!!)
        ride.onEvent(MeshProtocol.decodeFromRadio(MeshFrames.nodeInfo(5, "Mathias", "MS", null, 90, 1_800_000_000))!!)
        assertEquals(MeshUser("Mathias", "MS"), ride.myUser)
        assertTrue(ride.riders().isEmpty())
    }

    @Test
    fun `want config carries the nonce`() {
        val r = ProtoReader(MeshProtocol.wantConfig(0x7fff1234))
        assertEquals(3 to 0, r.tag())
        assertEquals(0x7fff1234L, r.varint())
        assertTrue(r.atEnd)
    }

    @Test
    fun `config complete and unknown packets`() {
        assertEquals(MeshEvent.ConfigComplete(55), MeshProtocol.decodeFromRadio(ProtoWriter().varint(7, 55).toByteArray()))
        assertNull(MeshProtocol.decodeFromRadio(MeshFrames.packet(9, port = 32, payload = byteArrayOf(1, 2, 3))))
        assertNull(MeshProtocol.decodeFromRadio(ByteArray(0)))
    }

    @Test
    fun `broken frames give null, never an exception`() {
        assertNull(MeshProtocol.decodeFromRadio(byteArrayOf(0x12, 0x7f, 0x01))) // length beyond the end
        assertNull(MeshProtocol.decodeFromRadio(byteArrayOf(0x00)))             // field 0
        assertNull(MeshProtocol.decodeFromRadio(byteArrayOf(0x0b)))             // group wire type
        assertNull(MeshProtocol.decodeFromRadio(ByteArray(12) { 0xff.toByte() })) // endless varint
    }

    @Test
    fun `names and texts from the air are cleaned`() {
        val e = assertIs<MeshEvent.Text>(MeshProtocol.decodeFromRadio(MeshFrames.textPacket(9, "a\u0000b\nc\u001b" + "x".repeat(500))))
        assertTrue(e.text.startsWith("ab cx"))
        assertEquals(MeshProtocol.MAX_TEXT, e.text.length)
        assertEquals("abc", MeshProtocol.clean("a\uD800b\uDC00c"))
        assertEquals("𝄞", MeshProtocol.clean("𝄞"))
    }
}
