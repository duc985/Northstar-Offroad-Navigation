package app.northstar.core.mesh

import java.security.SecureRandom
import java.util.Base64

/**
 * Meshtastic channels for group rides: a group is a channel (name + key) that every rider's node holds. Northstar
 * creates it as a SECONDARY channel in a free slot, so the node's primary channel (and its radio frequency) stays as it
 * is. Others join with a channel link / QR code in the Meshtastic format (`https://meshtastic.org/e/?add=true#…`), so a
 * rider with only the Meshtastic app can join, too. Protobufs: `channel.proto`, `apponly.proto`, `admin.proto`.
 *
 * A link comes from outside (QR code, message) – untrusted: [ChannelLink.parse] checks every length and returns null for
 * anything it does not understand.
 */
enum class ChannelRole { DISABLED, PRIMARY, SECONDARY }

/** One channel of a node; [psk] 0 bytes = no encryption, 1 byte = a Meshtastic default key, 16/32 bytes = AES key. */
class MeshChannel(val index: Int, val role: ChannelRole, val name: String, val psk: ByteArray) {
    /** Same group: same name and key (Meshtastic matches channels by these, not by the slot). */
    fun sameGroup(other: GroupChannel) = name == other.name && psk.contentEquals(other.psk)
    override fun toString() = "MeshChannel($index, $role, $name)"
}

/** A group as it travels in a link: name, key and – if known – the creator's radio settings. */
class GroupChannel(val name: String, val psk: ByteArray, val lora: LoraSettings? = null) {
    override fun equals(other: Any?) = other is GroupChannel && name == other.name && psk.contentEquals(other.psk)
    override fun hashCode() = name.hashCode() * 31 + psk.contentHashCode()
    override fun toString() = "GroupChannel($name)"
}

/**
 * The node's radio settings (LoRaConfig) that decide whether two nodes hear each other. [raw] = the message as the node
 * sent it, put into links unchanged (the Meshtastic app writes it when a rider joins with it).
 */
class LoraSettings(val raw: ByteArray, val usePreset: Boolean, val preset: Int, val region: Int, val channelNum: Int) {
    /** Region, preset and frequency slot agree – the nodes can hear each other (as long as the primary channels agree, too). */
    fun compatible(other: LoraSettings) =
        region == other.region && usePreset == other.usePreset && (!usePreset || preset == other.preset) && channelNum == other.channelNum

    val presetName: String get() = PRESETS.getOrNull(preset) ?: "preset $preset"
    val regionName: String get() = REGIONS.getOrNull(region) ?: "region $region"

    companion object {
        private val PRESETS = listOf("Long Fast", "Long Slow", "Very Long Slow", "Medium Slow", "Medium Fast", "Short Slow", "Short Fast", "Long Moderate", "Short Turbo")
        private val REGIONS = listOf("unset", "US", "EU 433", "EU 868", "CN", "JP", "ANZ", "KR", "TW", "RU", "IN", "NZ 865", "TH", "LoRa 2.4", "UA 433", "UA 868", "MY 433", "MY 919", "SG 923")

        /** Null if [raw] is no readable LoRaConfig. */
        fun parse(raw: ByteArray): LoraSettings? = try {
            val r = ProtoReader(raw)
            var usePreset = false
            var preset = 0
            var region = 0
            var channelNum = 0
            while (!r.atEnd) {
                val (field, wire) = r.tag()
                when {
                    field == 1 && wire == ProtoReader.WIRE_VARINT -> usePreset = r.varint() != 0L
                    field == 2 && wire == ProtoReader.WIRE_VARINT -> preset = r.varint().toInt()
                    field == 7 && wire == ProtoReader.WIRE_VARINT -> region = r.varint().toInt()
                    field == 11 && wire == ProtoReader.WIRE_VARINT -> channelNum = r.varint().toInt()
                    else -> r.skip(wire)
                }
            }
            LoraSettings(raw.copyOf(), usePreset, preset, region, channelNum)
        } catch (e: ProtoException) {
            null
        }
    }
}

object MeshChannels {
    /** Channel slots of a node (0 = primary). */
    const val SLOTS = 8

    /** Meshtastic allows names below 12 bytes. */
    const val MAX_NAME_BYTES = 11

    /** Group name as a channel name: letters, digits, space, - and _, at most [MAX_NAME_BYTES] bytes. */
    fun sanitizeName(name: String): String = typedName(name).trim()

    /** While typing: like [sanitizeName], but a space at the end stays (the next word follows). */
    fun typedName(name: String): String {
        val sb = StringBuilder()
        for (c in name.trimStart()) {
            if (!(c.isLetterOrDigit() || c == ' ' || c == '-' || c == '_')) continue
            if ((sb.toString() + c).toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES) break
            sb.append(c)
        }
        return sb.toString()
    }

    /** A new group: [name] (sanitized) with a random 256-bit key; [lora] = the own node's radio settings, if known. */
    fun newGroup(name: String, lora: LoraSettings?, random: SecureRandom = SecureRandom()): GroupChannel? {
        val n = sanitizeName(name)
        if (n.isEmpty()) return null
        return GroupChannel(n, ByteArray(32).also { random.nextBytes(it) }, lora)
    }

    /** True if the node already has [group], in any slot (the primary one included). */
    fun holds(channels: List<MeshChannel>, group: GroupChannel): Boolean =
        channels.any { it.role != ChannelRole.DISABLED && it.sameGroup(group) }

    /** The slot [group] goes into: the slot that already holds it (or a channel of that name), else the first free one; null if all are used. */
    fun slotFor(channels: List<MeshChannel>, group: GroupChannel): Int? {
        channels.firstOrNull { it.role != ChannelRole.DISABLED && it.sameGroup(group) }?.let { return it.index }
        channels.firstOrNull { it.role == ChannelRole.SECONDARY && it.name == group.name }?.let { return it.index }
        val used = channels.filter { it.role != ChannelRole.DISABLED }.map { it.index }.toSet()
        return (1 until SLOTS).firstOrNull { it !in used }
    }

    /** The node's channel that holds a group called [name] (secondary, or a primary with a private key). */
    fun find(channels: List<MeshChannel>, name: String?): MeshChannel? {
        if (name.isNullOrEmpty()) return null
        return channels.firstOrNull { it.role != ChannelRole.DISABLED && it.name == name && it.psk.size >= 16 }
    }

    /** Channels that could be a group (private key), for "Use this channel" when the group was set up elsewhere. */
    fun candidates(channels: List<MeshChannel>): List<MeshChannel> =
        channels.filter { it.role != ChannelRole.DISABLED && it.psk.size >= 16 && it.name.isNotEmpty() }
}

/** The Meshtastic channel link (also the content of its QR code). */
object ChannelLink {
    private const val BASE = "https://meshtastic.org/e/"
    /** Links are short (one channel ≈ 80 characters); anything much longer is not ours. */
    private const val MAX_CHARS = 2048

    /** Link that adds [group] to a node (the Meshtastic app keeps the node's other channels with "?add=true"). */
    fun of(group: GroupChannel): String {
        val set = ProtoWriter().message(1, settings(group.name, group.psk))
        group.lora?.let { set.bytes(2, it.raw) }
        return BASE + "?add=true#" + Base64.getUrlEncoder().withoutPadding().encodeToString(set.toByteArray())
    }

    /** The group in a link (its first channel with a name and a real key); null for anything else. */
    fun parse(text: String): GroupChannel? {
        val s = text.trim()
        if (s.length > MAX_CHARS) return null
        val hash = s.indexOf('#')
        if (hash < 0) return null
        val head = s.substring(0, hash).lowercase()
        if (!head.contains("meshtastic.org/e/") && !head.contains("meshtastic.org/v/")) return null
        val data = s.substring(hash + 1).replace('+', '-').replace('/', '_').trimEnd('=')
        val bytes = try {
            Base64.getUrlDecoder().decode(data)
        } catch (e: IllegalArgumentException) {
            return null
        }
        return try {
            readSet(ProtoReader(bytes))
        } catch (e: ProtoException) {
            null
        }
    }

    private fun readSet(r: ProtoReader): GroupChannel? {
        var first: Pair<String, ByteArray>? = null
        var lora: LoraSettings? = null
        var count = 0
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == ProtoReader.WIRE_LEN -> {
                    val s = readSettings(r.message())
                    if (++count > MeshChannels.SLOTS) return null
                    if (first == null && s != null) first = s
                }
                field == 2 && wire == ProtoReader.WIRE_LEN -> lora = LoraSettings.parse(r.bytes())
                else -> r.skip(wire)
            }
        }
        val (name, psk) = first ?: return null
        return GroupChannel(name, psk, lora)
    }

    /** Name and key of a ChannelSettings; null unless it has a name and a 16/32-byte key (a group, not a public channel). */
    internal fun readSettings(r: ProtoReader): Pair<String, ByteArray>? {
        var name = ""
        var psk = ByteArray(0)
        while (!r.atEnd) {
            val (field, wire) = r.tag()
            when {
                field == 2 && wire == ProtoReader.WIRE_LEN -> psk = r.bytes()
                field == 3 && wire == ProtoReader.WIRE_LEN -> name = MeshProtocol.clean(r.string())
                else -> r.skip(wire)
            }
        }
        if (name.isEmpty() || name.toByteArray(Charsets.UTF_8).size > MeshChannels.MAX_NAME_BYTES) return null
        if (psk.size != 16 && psk.size != 32) return null
        return name to psk
    }

    /** ChannelSettings for a group: name, key, full position precision (the group sees where everyone is). */
    internal fun settings(name: String, psk: ByteArray): ProtoWriter =
        ProtoWriter().bytes(2, psk).string(3, name).message(7, ProtoWriter().varint(1, 32))
}
