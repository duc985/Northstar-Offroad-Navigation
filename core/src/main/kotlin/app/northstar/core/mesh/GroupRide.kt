package app.northstar.core.mesh

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.LastFix

/**
 * The quick messages of a group ride. Sent as a normal Meshtastic text, so riders with the Meshtastic phone app read
 * them too; the tag at the end ("[ns:sos]") lets Northstar recognize them whatever language the text is in.
 */
enum class QuickStatus(val tag: String, val text: String, val urgent: Boolean = false) {
    OK("ok", "OK / waiting here"),
    BREAK("break", "Break / fuel / photo"),
    HELP("sos", "Breakdown / help!", urgent = true),
    MEET("meet", "Meeting point here");

    fun message(): String = "$text [ns:$tag]"

    companion object {
        private val TAG = Regex("""\[ns:([a-z]+)]\s*$""")

        /** The quick message in a received text, null for any other text. */
        fun of(text: String): QuickStatus? {
            val tag = TAG.find(text)?.groupValues?.get(1) ?: return null
            return entries.firstOrNull { it.tag == tag }
        }
    }
}

/** A node saved as group member: own name and color (ARGB). Stored locally, nothing leaves the tablet. */
data class GroupMember(val num: Int, val name: String, val color: Int)

/** The saved group members as text lines "a3f9b2c1|Tom|ffe53935" (prefs, settings backup). */
object GroupMembers {
    /** Colors offered for members, in order – well apart from the track colors. */
    val COLORS = listOf(0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF8E24AA, 0xFF00ACC1, 0xFFFB8C00, 0xFF43A047, 0xFFD81B60).map { it.toInt() }

    fun encode(members: Collection<GroupMember>): String = members.joinToString("\n") {
        "%08x|%s|%08x".format(it.num, sanitizeName(it.name), it.color)
    }

    /** Broken lines are dropped. */
    fun decode(text: String?): List<GroupMember> = text.orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.split('|')
        if (parts.size != 3) return@mapNotNull null
        val num = parts[0].toLongOrNull(16)?.takeIf { it in 0..0xffffffffL }?.toInt() ?: return@mapNotNull null
        val color = parts[2].toLongOrNull(16)?.takeIf { it in 0..0xffffffffL }?.toInt() ?: return@mapNotNull null
        GroupMember(num, sanitizeName(parts[1]), color)
    }.distinctBy { it.num }.toList()

    /** A name as typed: no separators or line breaks, at most 20 characters. */
    fun sanitizeName(name: String): String = MeshProtocol.clean(name).replace("|", "/").take(20).trim()

    /** The first color not used yet (or the next in turn). */
    fun nextColor(members: Collection<GroupMember>): Int =
        COLORS.firstOrNull { c -> members.none { it.color == c } } ?: COLORS[members.size % COLORS.size]
}

/** One other node as Northstar knows it now. Times are the tablet's clock ([System.currentTimeMillis]). */
data class Rider(
    val num: Int,
    /** Name from the node itself (Meshtastic long name), may be empty. */
    val nodeName: String = "",
    val shortName: String = "",
    val position: GeoPoint? = null,
    /** When [position] was valid. */
    val positionAtMs: Long? = null,
    val battery: Int? = null,
    val status: QuickStatus? = null,
    val statusAtMs: Long? = null,
    /** Last packet of any kind. */
    val heardAtMs: Long? = null,
)

/** How old a rider's last position is – drawn fainter the older it gets, but never removed. */
enum class Freshness { FRESH, STALE, OLD;
    companion object {
        const val STALE_MS = 2 * 60_000L
        const val OLD_MS = 10 * 60_000L
        fun of(ageMs: Long): Freshness = when {
            ageMs < STALE_MS -> FRESH
            ageMs < OLD_MS -> STALE
            else -> OLD
        }
    }
}

/** A meeting point on the map (own or from another rider). */
data class MeetingPoint(val id: Int, val point: GeoPoint, val name: String, val fromNum: Int, val atMs: Long, val expireMs: Long?)

/** Something to show briefly over the map, e.g. "Tom: Breakdown / help! · 1.4 km". */
data class GroupAlert(
    val fromNum: Int, val text: String, val status: QuickStatus?, val point: GeoPoint?, val atMs: Long,
    /** The place in a call for help may be far off ([HelpMessage]). */
    val uncertain: Boolean = false,
) {
    /** Breakdowns stay until tapped away. */
    val sticky: Boolean get() = status?.urgent == true
}

/**
 * State of a group ride: the other nodes with their last known position, the meeting points, the alerts. Pure logic –
 * the BLE link feeds [onEvent], the map and pages read [riders]. Not thread safe: one thread (or a lock) at a time.
 */
class GroupRide(private val clock: () -> Long = System::currentTimeMillis) {
    var myNum: Int? = null
        private set
    /** Name of the own node (from its node list) – sent when asking the others for theirs. */
    var myUser: MeshUser? = null
        private set

    private val riders = LinkedHashMap<Int, Rider>()
    private val meetings = LinkedHashMap<Int, MeetingPoint>()

    /** Each change counts up – cheap test for "redraw". */
    var version = 0
        private set

    fun riders(): List<Rider> = riders.values.toList()
    fun rider(num: Int): Rider? = riders[num]

    fun meetingPoints(): List<MeetingPoint> {
        val now = clock()
        meetings.values.removeAll { it.expireMs != null && it.expireMs < now }
        return meetings.values.toList()
    }

    /** Takes one event from the radio; returns an alert to show, if any. */
    fun onEvent(e: MeshEvent): GroupAlert? {
        val now = clock()
        when (e) {
            is MeshEvent.MyInfo -> { myNum = e.num; riders.remove(e.num) }
            is MeshEvent.ConfigComplete, is MeshEvent.Channel, is MeshEvent.Lora -> {}
            is MeshEvent.Node -> if (e.num == myNum) {
                if (e.user != null) myUser = e.user
            } else if (e.num != myNum && e.num != 0 && e.num != MeshProtocol.BROADCAST) {
                // From the node's list: times are the node's clock, which may be wrong – an old fix is shown as "old"
                val heard = e.lastHeardS?.let { (it * 1000).coerceAtMost(now) }
                // The node keeps everyone it ever heard: only those of the last hours, and not more than fit
                if (e.num !in riders && (heard == null || now - heard > NODE_LIST_MAX_AGE_MS || riders.size >= MAX_RIDERS)) return null
                val r = riders[e.num] ?: Rider(e.num)
                riders[e.num] = r.copy(
                    nodeName = e.user?.longName ?: r.nodeName,
                    shortName = e.user?.shortName ?: r.shortName,
                    position = e.position?.point ?: r.position,
                    positionAtMs = if (e.position != null) heard ?: (now - Freshness.OLD_MS) else r.positionAtMs,
                    battery = e.battery ?: r.battery,
                    heardAtMs = maxOf(r.heardAtMs ?: 0, heard ?: 0).takeIf { it > 0 },
                )
            }
            is MeshEvent.Text -> {
                if (!heard(e.head, now)) return null
                val status = QuickStatus.of(e.text)
                val r = riders.getValue(e.head.from)
                val place = if (status == QuickStatus.HELP) HelpMessage.place(e.text) else null
                if (status != null) riders[e.head.from] = r.withPlace(place, now).copy(status = status, statusAtMs = now)
                version++
                val text = status?.text ?: e.text.substringBefore(" [ns:").take(80)
                return GroupAlert(e.head.from, text, status, if (status == QuickStatus.MEET) null else riders.getValue(e.head.from).position, now, place?.uncertain == true)
            }
            is MeshEvent.PositionReport -> {
                if (!heard(e.head, now)) return null
                riders[e.head.from] = riders.getValue(e.head.from).copy(position = e.position.point, positionAtMs = now)
            }
            is MeshEvent.UserReport -> {
                if (!heard(e.head, now)) return null
                riders[e.head.from] = riders.getValue(e.head.from).copy(nodeName = e.user.longName, shortName = e.user.shortName)
            }
            is MeshEvent.Battery -> {
                if (!heard(e.head, now)) return null
                riders[e.head.from] = riders.getValue(e.head.from).copy(battery = e.percent)
            }
            is MeshEvent.WaypointReport -> {
                if (!heard(e.head, now)) return null
                val w = e.waypoint
                if (w.point == null) meetings.remove(w.id)
                else if (meetings.size < MAX_MEETINGS || w.id in meetings) {
                    meetings[w.id] = MeetingPoint(w.id, w.point, w.name, e.head.from, now, w.expireS?.let { it * 1000 })
                }
            }
        }
        version++
        return null
    }

    /** A meeting point the rider set here (also sent over the radio). */
    fun addOwnMeeting(id: Int, point: GeoPoint, name: String, expireMs: Long?) {
        meetings[id] = MeetingPoint(id, point, name, myNum ?: 0, clock(), expireMs)
        version++
    }

    fun removeMeeting(id: Int) { if (meetings.remove(id) != null) version++ }

    /** Forget a node (it reappears with its next packet). */
    fun forget(num: Int) { if (riders.remove(num) != null) version++ }

    /** The place from a call for help, unless a newer one is known. Of unknown age: only if there is none at all, shown as old. */
    private fun Rider.withPlace(place: HelpMessage.Place?, now: Long): Rider {
        val at = place?.let { now - (it.ageMs ?: Freshness.OLD_MS) } ?: return this
        val known = position != null
        return if (known && (place.ageMs == null || at < (positionAtMs ?: 0))) this else copy(position = place.point, positionAtMs = at)
    }

    /** Notes the sender as heard; false for packets of the own node or nonsense senders. */
    private fun heard(head: PacketHead, now: Long): Boolean {
        val from = head.from
        if (from == 0 || from == MeshProtocol.BROADCAST || from == myNum) return false
        if (from !in riders && riders.size >= MAX_RIDERS) {
            // A crowded channel: drop the node not heard for the longest time
            riders.values.minByOrNull { it.heardAtMs ?: 0 }?.let { riders.remove(it.num) }
        }
        riders[from] = (riders[from] ?: Rider(from)).copy(heardAtMs = now)
        return true
    }

    companion object {
        const val MAX_RIDERS = 64
        const val MAX_MEETINGS = 16
        const val NODE_LIST_MAX_AGE_MS = 12 * 3600_000L
    }
}

/** What the map and the list show for one rider. */
data class RiderView(
    val rider: Rider,
    /** Saved member or null (a node seen on the channel). */
    val member: GroupMember?,
    val label: String,
    val distanceM: Double?,
    val ageMs: Long?,
    val freshness: Freshness,
)

object RiderViews {
    /** Label: member name, else the node's own name, else "Node a3f9". */
    fun label(r: Rider, member: GroupMember?): String = member?.name?.takeIf { it.isNotBlank() }
        ?: r.nodeName.takeIf { it.isNotBlank() }
        ?: r.shortName.takeIf { it.isNotBlank() }
        ?: "Node ${MeshProtocol.shortId(r.num)}"

    /** Riders to show, nearest first; [onlyGroup]: just saved members. */
    fun of(riders: List<Rider>, members: List<GroupMember>, me: GeoPoint?, onlyGroup: Boolean, now: Long): List<RiderView> {
        val byNum = members.associateBy { it.num }
        return riders.mapNotNull { r ->
            val m = byNum[r.num]
            if (onlyGroup && m == null) return@mapNotNull null
            val age = r.positionAtMs?.let { (now - it).coerceAtLeast(0) }
            RiderView(r, m, label(r, m), if (me != null && r.position != null) distanceMeters(me, r.position) else null,
                age, age?.let { Freshness.of(it) } ?: Freshness.OLD)
        }.sortedWith(compareBy<RiderView> { it.member == null }.thenBy { it.distanceM ?: Double.MAX_VALUE })
    }

    /** "45 s ago", "6 min ago", "2 h ago". */
    fun ageText(ageMs: Long): String {
        val s = ageMs / 1000
        return when {
            s < 60 -> "$s s ago"
            s < 3600 -> "${s / 60} min ago"
            s < 48 * 3600 -> "${s / 3600} h ago"
            else -> "${s / 86400} d ago"
        }
    }
}

/**
 * The own position as it may go out by a tap (meeting point, search): measured by the GPS, not simulated, and from right
 * now ([elapsedMs]: monotonic clock). An old one would reach the others as the current one. Null = send none.
 */
fun GpsFix.forRadio(elapsedMs: Long): GeoPoint? = GeoPoint(lat, lon).takeIf { !simulated && elapsedMs - receivedAtMs in 0 until LastFix.CURRENT_MS }

/** When the tablet's position goes out again: every [intervalMs], sooner after a move of [moveM] (never under [minMs]). */
class PositionSchedule(var intervalMs: Long = 60_000, private val minMs: Long = 30_000, private val moveM: Double = 500.0) {
    private var lastAtMs: Long? = null
    private var lastPoint: GeoPoint? = null

    fun due(p: GeoPoint, now: Long): Boolean {
        val at = lastAtMs ?: return true
        val since = now - at
        if (since < 0) return true // clock went back
        if (since < minMs) return false
        return since >= intervalMs || lastPoint?.let { distanceMeters(it, p) >= moveM } == true
    }

    fun sent(p: GeoPoint, now: Long) { lastAtMs = now; lastPoint = p }

    fun reset() { lastAtMs = null; lastPoint = null }
}
