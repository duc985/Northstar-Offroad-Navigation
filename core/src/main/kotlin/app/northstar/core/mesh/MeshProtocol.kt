package app.northstar.core.mesh

import app.northstar.core.GeoPoint

/**
 * The part of the Meshtastic phone API (protobufs `mesh.proto`, `telemetry.proto`) that group rides need: the own node,
 * other nodes with name, position and battery, text messages and waypoints. Everything comes from the radio, i.e. from
 * anyone on the channel – read defensively: [decodeFromRadio] returns null for what it does not understand and never throws.
 */
object MeshProtocol {
    // BLE GATT (firmware 2.x)
    const val SERVICE_UUID = "6ba1b218-15a8-461f-9fa8-5dcae273eafd"
    const val TO_RADIO_UUID = "f75c76d2-129e-4dad-a1dd-7866124401e7"
    const val FROM_RADIO_UUID = "2c55e69e-4993-11ed-b878-0242ac120002"
    /** FromRadio of firmware before 2.x – used if the node offers no [FROM_RADIO_UUID]. */
    const val FROM_RADIO_OLD_UUID = "8ba2bcc2-ee02-4a55-a531-c525c5e454d5"
    const val FROM_NUM_UUID = "ed9da18c-a800-4f66-a670-aa7547e34453"

    const val BROADCAST = -1 // 0xFFFFFFFF

    const val PORT_TEXT = 1
    const val PORT_POSITION = 3
    const val PORT_NODEINFO = 4
    const val PORT_ADMIN = 6
    const val PORT_WAYPOINT = 8
    const val PORT_TELEMETRY = 67

    /** Longest text taken from a packet (names, messages) – the rest is cut. */
    const val MAX_TEXT = 200

    /** Node number as Meshtastic shows it: "!a3f9b2c1". */
    fun nodeId(num: Int): String = "!" + String.format("%08x", num)

    /** The last four hex digits – how Meshtastic names a node without a name. */
    fun shortId(num: Int): String = String.format("%08x", num).takeLast(4)

    fun decodeFromRadio(bytes: ByteArray): MeshEvent? = try {
        readFromRadio(ProtoReader(bytes))
    } catch (e: ProtoException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    // ---- writing (ToRadio) ----

    /** Asks the node for its node list and config; it answers with [MeshEvent.ConfigComplete] carrying [nonce]. */
    fun wantConfig(nonce: Int): ByteArray = ProtoWriter().varint(3, nonce.toLong() and 0xffffffffL).toByteArray()

    /** A text message on [channel] to everyone. */
    fun text(text: String, channel: Int = 0): ByteArray =
        packet(BROADCAST, channel, PORT_TEXT, text.take(MAX_TEXT).toByteArray(Charsets.UTF_8))

    /** The tablet's position, to everyone (the own node takes it as its position, too). [timeS]: Unix seconds. */
    fun position(p: GeoPoint, altitudeM: Double?, timeS: Long, channel: Int = 0): ByteArray {
        val pos = ProtoWriter()
            .fixed32(1, toE7(p.lat))
            .fixed32(2, toE7(p.lon))
        altitudeM?.takeIf { it.isFinite() }?.let { pos.varint(3, it.toLong()) }
        pos.fixed32(4, timeS.toInt())
        return packet(BROADCAST, channel, PORT_POSITION, pos.toByteArray())
    }

    /** A shared waypoint (meeting point) to everyone; [expireS]: Unix seconds when it disappears in other apps. */
    fun waypoint(id: Int, p: GeoPoint, name: String, description: String, expireS: Long, channel: Int = 0): ByteArray {
        val w = ProtoWriter()
            .varint(1, id.toLong() and 0xffffffffL)
            .fixed32(2, toE7(p.lat))
            .fixed32(3, toE7(p.lon))
            .varint(4, expireS)
            .string(6, name.take(30))
            .string(7, description.take(100))
            .fixed32(8, 0x1F4CD) // 📍
        return packet(BROADCAST, channel, PORT_WAYPOINT, w.toByteArray())
    }

    /**
     * "Who is around?": the own position (or an empty one) to everyone, asking for an answer – nodes in range reply with
     * their position (Meshtastic throttles replies to a few minutes per node).
     */
    fun requestPositions(p: GeoPoint?, altitudeM: Double?, timeS: Long, channel: Int = 0): ByteArray {
        val pos = ProtoWriter()
        if (p != null) {
            pos.fixed32(1, toE7(p.lat)).fixed32(2, toE7(p.lon))
            altitudeM?.takeIf { it.isFinite() }?.let { pos.varint(3, it.toLong()) }
            pos.fixed32(4, timeS.toInt())
        }
        return packet(BROADCAST, channel, PORT_POSITION, pos.toByteArray(), wantResponse = true)
    }

    /** The own node's name to everyone, asking the others for theirs (they answer with their node info). */
    fun requestNodeInfo(myNum: Int, user: MeshUser, channel: Int = 0): ByteArray {
        val u = ProtoWriter().string(1, nodeId(myNum)).string(2, user.longName.take(39)).string(3, user.shortName.take(4))
        return packet(BROADCAST, channel, PORT_NODEINFO, u.toByteArray(), wantResponse = true)
    }

    /**
     * Writes a channel to the own node ([myNum]; AdminMessage set_channel). The firmware takes admin messages from the
     * connected phone without a session key and keeps the other channels; the node does not restart. [group] null clears
     * the slot (role DISABLED). Slot 0 (primary) is never written.
     */
    fun setChannel(myNum: Int, index: Int, group: GroupChannel?): ByteArray {
        require(index in 1 until MeshChannels.SLOTS) { "slot $index" }
        val ch = ProtoWriter().varint(1, index.toLong())
        if (group != null) ch.message(2, ChannelLink.settings(group.name, group.psk)).varint(3, ChannelRole.SECONDARY.ordinal.toLong())
        else ch.message(2, ProtoWriter()).varint(3, ChannelRole.DISABLED.ordinal.toLong())
        val admin = ProtoWriter().message(33, ch)
        return packet(myNum, 0, PORT_ADMIN, admin.toByteArray())
    }

    private fun packet(to: Int, channel: Int, port: Int, payload: ByteArray, wantResponse: Boolean = false): ByteArray {
        val data = ProtoWriter().varint(1, port.toLong()).bytes(2, payload)
        if (wantResponse) data.varint(3, 1)
        val mp = ProtoWriter().fixed32(2, to)
        if (channel != 0) mp.varint(3, channel.toLong())
        mp.message(4, data)
        return ProtoWriter().message(1, mp).toByteArray()
    }

    private fun toE7(deg: Double): Int = Math.round(deg * 1e7).toInt()

    // ---- reading (FromRadio) ----

    private fun readFromRadio(r: ProtoReader): MeshEvent? {
        var event: MeshEvent? = null
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 2 && wire == ProtoReader.WIRE_LEN -> event = readPacket(r.message())
                field == 3 && wire == ProtoReader.WIRE_LEN -> event = readMyInfo(r.message())
                field == 4 && wire == ProtoReader.WIRE_LEN -> event = readNodeInfo(r.message())
                field == 5 && wire == ProtoReader.WIRE_LEN -> event = readConfig(r.message())
                field == 10 && wire == ProtoReader.WIRE_LEN -> event = readChannel(r.message())
                field == 7 && wire == ProtoReader.WIRE_VARINT -> event = MeshEvent.ConfigComplete(r.varint().toInt())
                else -> r.skip(wire)
            }
        }
        return event
    }

    /** Only the LoRa part of the config (radio settings); the rest is skipped. */
    private fun readConfig(r: ProtoReader): MeshEvent? {
        var lora: LoraSettings? = null
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            if (field == 6 && wire == ProtoReader.WIRE_LEN) lora = LoraSettings.parse(r.bytes()) else r.skip(wire)
        }
        return lora?.let { MeshEvent.Lora(it) }
    }

    private fun readChannel(r: ProtoReader): MeshEvent? {
        var index = -1
        var role = 0
        var name = ""
        var psk = ByteArray(0)
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == ProtoReader.WIRE_VARINT -> index = r.varint().toInt()
                field == 3 && wire == ProtoReader.WIRE_VARINT -> role = r.varint().toInt()
                field == 2 && wire == ProtoReader.WIRE_LEN -> {
                    val s = r.message()
                    while (!s.atEnd) {
                        val (f, w) = s.tag()
                        when {
                            f == 2 && w == ProtoReader.WIRE_LEN -> psk = s.bytes().takeIf { it.size <= 32 } ?: ByteArray(0)
                            f == 3 && w == ProtoReader.WIRE_LEN -> name = clean(s.string()).take(MeshChannels.MAX_NAME_BYTES * 2)
                            else -> s.skip(w)
                        }
                    }
                }
                else -> r.skip(wire)
            }
        }
        if (index !in 0 until MeshChannels.SLOTS) return null
        return MeshEvent.Channel(MeshChannel(index, ChannelRole.entries.getOrElse(role) { ChannelRole.DISABLED }, name, psk))
    }

    private fun readMyInfo(r: ProtoReader): MeshEvent? {
        var num: Int? = null
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            if (field == 1 && wire == ProtoReader.WIRE_VARINT) num = r.varint().toInt() else r.skip(wire)
        }
        return num?.let { MeshEvent.MyInfo(it) }
    }

    private fun readNodeInfo(r: ProtoReader): MeshEvent? {
        var num: Int? = null
        var user: MeshUser? = null
        var position: MeshPosition? = null
        var battery: Int? = null
        var lastHeardS: Long? = null
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == ProtoReader.WIRE_VARINT -> num = r.varint().toInt()
                field == 2 && wire == ProtoReader.WIRE_LEN -> user = readUser(r.message())
                field == 3 && wire == ProtoReader.WIRE_LEN -> position = readPosition(r.message())
                field == 5 && wire == ProtoReader.WIRE_FIXED32 -> lastHeardS = r.fixed32().toLong() and 0xffffffffL
                field == 6 && wire == ProtoReader.WIRE_LEN -> battery = readDeviceMetrics(r.message())
                else -> r.skip(wire)
            }
        }
        return num?.let { MeshEvent.Node(it, user, position, battery, lastHeardS?.takeIf { s -> s > 0 }) }
    }

    private fun readPacket(r: ProtoReader): MeshEvent? {
        var from = 0
        var to = 0
        var channel = 0
        var port = -1
        var payload: ByteArray? = null
        var rxTimeS = 0L
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == ProtoReader.WIRE_FIXED32 -> from = r.fixed32()
                field == 2 && wire == ProtoReader.WIRE_FIXED32 -> to = r.fixed32()
                field == 3 && wire == ProtoReader.WIRE_VARINT -> channel = r.varint().toInt()
                field == 4 && wire == ProtoReader.WIRE_LEN -> {
                    val d = r.message()
                    while (!d.atEnd) {
                        val (f, w) = d.tag()
                        when {
                            f == 1 && w == ProtoReader.WIRE_VARINT -> port = d.varint().toInt()
                            f == 2 && w == ProtoReader.WIRE_LEN -> payload = d.bytes()
                            else -> d.skip(w)
                        }
                    }
                }
                field == 7 && wire == ProtoReader.WIRE_FIXED32 -> rxTimeS = r.fixed32().toLong() and 0xffffffffL
                else -> r.skip(wire)
            }
        }
        val p = payload ?: return null // encrypted for another channel, or empty
        if (from == 0) return null
        val head = PacketHead(from, to, channel, rxTimeS.takeIf { it > 0 })
        val body = ProtoReader(p)
        return when (port) {
            PORT_TEXT -> MeshEvent.Text(head, clean(String(p, Charsets.UTF_8)))
            PORT_POSITION -> readPosition(body)?.let { MeshEvent.PositionReport(head, it) }
            PORT_NODEINFO -> readUser(body)?.let { MeshEvent.UserReport(head, it) }
            PORT_TELEMETRY -> readTelemetry(body)?.let { MeshEvent.Battery(head, it) }
            PORT_WAYPOINT -> readWaypoint(body)?.let { MeshEvent.WaypointReport(head, it) }
            else -> null
        }
    }

    private fun readUser(r: ProtoReader): MeshUser? {
        var long = ""
        var short = ""
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 2 && wire == ProtoReader.WIRE_LEN -> long = clean(r.string())
                field == 3 && wire == ProtoReader.WIRE_LEN -> short = clean(r.string()).take(8)
                else -> r.skip(wire)
            }
        }
        return if (long.isEmpty() && short.isEmpty()) null else MeshUser(long, short)
    }

    /** Null without a usable fix (Meshtastic sends 0/0 or nothing when it has none). */
    private fun readPosition(r: ProtoReader): MeshPosition? {
        var lat: Int? = null
        var lon: Int? = null
        var alt: Int? = null
        var timeS = 0L
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == ProtoReader.WIRE_FIXED32 -> lat = r.fixed32()
                field == 2 && wire == ProtoReader.WIRE_FIXED32 -> lon = r.fixed32()
                field == 3 && wire == ProtoReader.WIRE_VARINT -> alt = r.varint().toInt()
                field == 4 && wire == ProtoReader.WIRE_FIXED32 -> timeS = r.fixed32().toLong() and 0xffffffffL
                else -> r.skip(wire)
            }
        }
        val point = point(lat, lon) ?: return null
        return MeshPosition(point, alt?.takeIf { it in -1000..10000 }, timeS.takeIf { it > 0 })
    }

    private fun readDeviceMetrics(r: ProtoReader): Int? {
        var battery: Int? = null
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            if (field == 1 && wire == ProtoReader.WIRE_VARINT) battery = r.varint().toInt() else r.skip(wire)
        }
        // 101 = powered from USB/external (Meshtastic convention)
        return battery?.takeIf { it in 0..101 }
    }

    private fun readTelemetry(r: ProtoReader): Int? {
        var battery: Int? = null
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            if (field == 2 && wire == ProtoReader.WIRE_LEN) battery = readDeviceMetrics(r.message()) else r.skip(wire)
        }
        return battery
    }

    private fun readWaypoint(r: ProtoReader): MeshWaypoint? {
        var id = 0
        var lat: Int? = null
        var lon: Int? = null
        var expireS = 0L
        var name = ""
        var description = ""
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == ProtoReader.WIRE_VARINT -> id = r.varint().toInt()
                field == 2 && wire == ProtoReader.WIRE_FIXED32 -> lat = r.fixed32()
                field == 3 && wire == ProtoReader.WIRE_FIXED32 -> lon = r.fixed32()
                field == 4 && wire == ProtoReader.WIRE_VARINT -> expireS = r.varint()
                field == 6 && wire == ProtoReader.WIRE_LEN -> name = clean(r.string()).take(30)
                field == 7 && wire == ProtoReader.WIRE_LEN -> description = clean(r.string()).take(100)
                else -> r.skip(wire)
            }
        }
        // A waypoint without a position is a deletion in Meshtastic
        return MeshWaypoint(id, point(lat, lon), name, description, expireS.takeIf { it > 0 })
    }

    private fun point(latE7: Int?, lonE7: Int?): GeoPoint? {
        if (latE7 == null || lonE7 == null || (latE7 == 0 && lonE7 == 0)) return null
        val lat = latE7 / 1e7
        val lon = lonE7 / 1e7
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return GeoPoint(lat, lon)
    }

    /** Text from the air: no control characters, no broken surrogates, limited length. */
    internal fun clean(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length && sb.length < MAX_TEXT) {
            val c = s[i]
            when {
                c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate() -> { sb.append(c).append(s[i + 1]); i++ }
                c.isSurrogate() -> {}
                c == '\n' || c == '\t' -> sb.append(' ')
                Character.isISOControl(c) || c == '�' -> {}
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString().trim()
    }
}

/** Sender and receiver of a packet; [rxTimeS] = when the own node heard it (Unix seconds, null if it had no clock). */
data class PacketHead(val from: Int, val to: Int, val channel: Int, val rxTimeS: Long?)

data class MeshUser(val longName: String, val shortName: String)

data class MeshPosition(val point: GeoPoint, val altitudeM: Int?, val timeS: Long?)

/** [point] null = the sender deleted the waypoint. */
data class MeshWaypoint(val id: Int, val point: GeoPoint?, val name: String, val description: String, val expireS: Long?)

sealed interface MeshEvent {
    /** Number of the own node (the one connected over BLE). */
    data class MyInfo(val num: Int) : MeshEvent

    /** A node from the own node's list (sent once after connecting). */
    data class Node(val num: Int, val user: MeshUser?, val position: MeshPosition?, val battery: Int?, val lastHeardS: Long?) : MeshEvent

    /** One of the own node's channel slots (all of them come after connecting, and after every [MeshProtocol.wantConfig]). */
    data class Channel(val channel: MeshChannel) : MeshEvent

    /** The own node's radio settings. */
    data class Lora(val settings: LoraSettings) : MeshEvent

    /** The node list is complete. */
    data class ConfigComplete(val nonce: Int) : MeshEvent

    data class Text(val head: PacketHead, val text: String) : MeshEvent
    data class PositionReport(val head: PacketHead, val position: MeshPosition) : MeshEvent
    data class UserReport(val head: PacketHead, val user: MeshUser) : MeshEvent
    data class Battery(val head: PacketHead, val percent: Int) : MeshEvent
    data class WaypointReport(val head: PacketHead, val waypoint: MeshWaypoint) : MeshEvent
}
