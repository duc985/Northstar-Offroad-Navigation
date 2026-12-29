package app.northstar.core.mesh

import app.northstar.core.GeoPoint

/** Builds FromRadio frames as a Meshtastic node sends them – for tests, fuzz seeds and the demo riders of the group ride module. */
object MeshFrames {
    fun myInfo(num: Int) = ProtoWriter().message(3, ProtoWriter().varint(1, num.toLong() and 0xffffffffL)).toByteArray()

    fun nodeInfo(num: Int, long: String, short: String, p: GeoPoint?, battery: Int?, lastHeardS: Long): ByteArray {
        val n = ProtoWriter().varint(1, num.toLong() and 0xffffffffL)
            .message(2, ProtoWriter().string(1, MeshProtocol.nodeId(num)).string(2, long).string(3, short))
        if (p != null) n.message(3, position(p, 300))
        n.fixed32(5, lastHeardS.toInt())
        if (battery != null) n.message(6, ProtoWriter().varint(1, battery.toLong()))
        return ProtoWriter().message(4, n).toByteArray()
    }

    /** A channel slot of the own node; [psk] e.g. byteArrayOf(1) for the default key of the primary channel. */
    fun channel(index: Int, role: ChannelRole, name: String, psk: ByteArray): ByteArray {
        val c = ProtoWriter().varint(1, index.toLong())
        if (role != ChannelRole.DISABLED) c.message(2, ProtoWriter().bytes(2, psk).string(3, name))
        c.varint(3, role.ordinal.toLong())
        return ProtoWriter().message(10, c).toByteArray()
    }

    /** LoRaConfig: preset (0 = Long Fast), region (3 = EU 868). */
    fun loraConfig(preset: Int = 0, region: Int = 3, channelNum: Int = 0): ByteArray {
        val l = ProtoWriter().varint(1, 1).varint(2, preset.toLong()).varint(7, region.toLong()).varint(8, 3)
        if (channelNum != 0) l.varint(11, channelNum.toLong())
        return l.toByteArray()
    }

    /** The config frame with only its LoRa part. */
    fun lora(preset: Int = 0, region: Int = 3, channelNum: Int = 0) =
        ProtoWriter().message(5, ProtoWriter().bytes(6, loraConfig(preset, region, channelNum))).toByteArray()

    fun position(p: GeoPoint?, altitude: Int?): ProtoWriter {
        val w = ProtoWriter()
        w.fixed32(1, p?.let { Math.round(it.lat * 1e7).toInt() } ?: 0)
        w.fixed32(2, p?.let { Math.round(it.lon * 1e7).toInt() } ?: 0)
        if (altitude != null) w.varint(3, altitude.toLong())
        return w
    }

    fun packet(from: Int, port: Int, payload: ByteArray, to: Int = MeshProtocol.BROADCAST): ByteArray {
        val mp = ProtoWriter().fixed32(1, from).fixed32(2, to)
            .message(4, ProtoWriter().varint(1, port.toLong()).bytes(2, payload))
            .fixed32(7, 1_800_000_000)
        return ProtoWriter().varint(1, 1).message(2, mp).toByteArray()
    }

    fun positionPacket(from: Int, p: GeoPoint?, altitude: Int? = 400) =
        packet(from, MeshProtocol.PORT_POSITION, position(p, altitude).toByteArray())

    fun textPacket(from: Int, text: String) = packet(from, MeshProtocol.PORT_TEXT, text.toByteArray())

    fun telemetryPacket(from: Int, battery: Int) =
        packet(from, MeshProtocol.PORT_TELEMETRY, ProtoWriter().fixed32(1, 1).message(2, ProtoWriter().varint(1, battery.toLong())).toByteArray())

    fun waypointPacket(from: Int, id: Int, p: GeoPoint?, name: String) = packet(from, MeshProtocol.PORT_WAYPOINT,
        ProtoWriter().varint(1, id.toLong()).also { w -> if (p != null) { w.fixed32(2, Math.round(p.lat * 1e7).toInt()); w.fixed32(3, Math.round(p.lon * 1e7).toInt()) } }
            .string(6, name).toByteArray())
}
