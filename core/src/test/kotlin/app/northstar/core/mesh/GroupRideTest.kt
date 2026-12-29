package app.northstar.core.mesh

import app.northstar.core.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GroupRideTest {
    private var now = 1_800_000_000_000L
    private val ride = GroupRide { now }
    private val me = GeoPoint(46.0, 14.0)

    private fun feed(bytes: ByteArray) = ride.onEvent(MeshProtocol.decodeFromRadio(bytes)!!)

    @Test
    fun `last position stays and gets older instead of disappearing`() {
        feed(MeshFrames.myInfo(1))
        feed(MeshFrames.positionPacket(2, GeoPoint(46.01, 14.0)))
        var v = RiderViews.of(ride.riders(), emptyList(), me, onlyGroup = false, now).single()
        assertEquals(Freshness.FRESH, v.freshness)
        assertEquals(1112.0, v.distanceM!!, 5.0)
        assertEquals("Node 0002", v.label)

        now += 5 * 60_000
        feed(MeshFrames.textPacket(2, "hello")) // heard, but no new position
        v = RiderViews.of(ride.riders(), emptyList(), me, false, now).single()
        assertEquals(Freshness.STALE, v.freshness)
        assertEquals("5 min ago", RiderViews.ageText(v.ageMs!!))

        now += 60 * 60_000
        v = RiderViews.of(ride.riders(), emptyList(), me, false, now).single()
        assertEquals(Freshness.OLD, v.freshness)
        assertNotNull(v.rider.position)
    }

    @Test
    fun `own node never shows as a rider`() {
        feed(MeshFrames.myInfo(1))
        feed(MeshFrames.positionPacket(1, GeoPoint(46.0, 14.0)))
        feed(MeshFrames.nodeInfo(1, "Me", "ME", me, 90, now / 1000))
        assertTrue(ride.riders().isEmpty())
    }

    @Test
    fun `members get their name, filter shows only the group`() {
        feed(MeshFrames.nodeInfo(2, "Heltec 1", "H1", GeoPoint(46.02, 14.0), 80, now / 1000))
        feed(MeshFrames.positionPacket(3, GeoPoint(46.001, 14.0)))
        val members = listOf(GroupMember(2, "Tom", GroupMembers.COLORS[0]))
        val all = RiderViews.of(ride.riders(), members, me, false, now)
        assertEquals(listOf("Tom", "Node 0003"), all.map { it.label }) // members first
        assertEquals(80, all[0].rider.battery)
        assertEquals(listOf("Tom"), RiderViews.of(ride.riders(), members, me, true, now).map { it.label })
    }

    @Test
    fun `old nodes from the node list are left out`() {
        feed(MeshFrames.nodeInfo(4, "Old", "OLD", GeoPoint(46.0, 14.0), null, now / 1000 - 3 * 86400))
        assertTrue(ride.riders().isEmpty())
    }

    @Test
    fun `quick messages give alerts, breakdown stays`() {
        feed(MeshFrames.positionPacket(2, GeoPoint(46.01, 14.0)))
        val a = feed(MeshFrames.textPacket(2, QuickStatus.HELP.message()))!!
        assertEquals(QuickStatus.HELP, a.status)
        assertEquals("Breakdown / help!", a.text)
        assertTrue(a.sticky)
        assertNotNull(a.point)
        assertEquals(QuickStatus.HELP, ride.rider(2)!!.status)
        val ok = feed(MeshFrames.textPacket(2, QuickStatus.OK.message()))!!
        assertFalse(ok.sticky)
        val plain = feed(MeshFrames.textPacket(5, "Where are you?"))!!
        assertNull(plain.status)
        assertEquals("Where are you?", plain.text)
    }

    @Test
    fun `meeting points come and go`() {
        feed(MeshFrames.waypointPacket(2, 9, GeoPoint(46.1, 14.1), "Meeting point"))
        assertEquals(1, ride.meetingPoints().size)
        feed(MeshFrames.waypointPacket(2, 9, null, "")) // deleted
        assertTrue(ride.meetingPoints().isEmpty())
        ride.addOwnMeeting(1, me, "Meeting point", now + 1000)
        assertEquals(1, ride.meetingPoints().size)
        now += 2000
        assertTrue(ride.meetingPoints().isEmpty())
    }

    @Test
    fun `a crowded channel does not grow without end`() {
        for (i in 10 until 10 + GroupRide.MAX_RIDERS + 20) feed(MeshFrames.positionPacket(i, GeoPoint(46.0, 14.0)))
        assertEquals(GroupRide.MAX_RIDERS, ride.riders().size)
    }

    @Test
    fun `members survive storing, broken lines are dropped`() {
        val members = listOf(GroupMember(0xa3f9b2c1.toInt(), "Tom | the fast", GroupMembers.COLORS[1]), GroupMember(5, "Markus\n", GroupMembers.COLORS[2]))
        val back = GroupMembers.decode(GroupMembers.encode(members) + "\nnonsense\nzz|x|1")
        assertEquals(listOf("Tom / the fast", "Markus"), back.map { it.name })
        assertEquals(members.map { it.num }, back.map { it.num })
        assertEquals(members.map { it.color }, back.map { it.color })
        assertEquals(GroupMembers.COLORS[0], GroupMembers.nextColor(back))
    }

    @Test
    fun `position goes out on time or after a move, not too often`() {
        val s = PositionSchedule(intervalMs = 60_000, minMs = 30_000, moveM = 500.0)
        assertTrue(s.due(me, 0)); s.sent(me, 0)
        assertFalse(s.due(me, 10_000))
        assertFalse(s.due(GeoPoint(46.1, 14.0), 20_000)) // moved, but under the minimum
        assertTrue(s.due(GeoPoint(46.1, 14.0), 31_000))
        assertFalse(s.due(me, 59_000))
        assertTrue(s.due(me, 60_000))
    }

    @Test
    fun `only a measured position from right now goes out by a tap`() {
        fun fix(simulated: Boolean = false) = app.northstar.core.nav.GpsFix(30.0, -40.0, 0.0, null, 5.0, 1_800_000_000_000L, simulated, receivedAtMs = 50_000L)
        assertEquals(GeoPoint(30.0, -40.0), fix().forRadio(59_999L))
        assertNull(fix().forRadio(60_000L), "GPS lost")
        assertNull(fix().forRadio(49_000L), "clock went back")
        assertNull(fix(simulated = true).forRadio(50_000L))
    }
}
