package app.northstar.core.mesh

import java.security.SecureRandom
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeshChannelsTest {
    private val key = ByteArray(32) { (it * 7).toByte() }
    private val eu = LoraSettings.parse(MeshFrames.loraConfig(preset = 0, region = 3))!!

    @Test
    fun `a group link survives the round trip, with the creator's radio settings`() {
        val g = GroupChannel("TET Pyren", key, eu)
        val link = ChannelLink.of(g)
        assertTrue(link.startsWith("https://meshtastic.org/e/?add=true#"), link)
        assertFalse(link.substringAfter('#').contains('='), "no padding")
        val back = assertNotNull(ChannelLink.parse(link))
        assertEquals("TET Pyren", back.name)
        assertContentEquals(key, back.psk)
        val lora = assertNotNull(back.lora)
        assertEquals(3, lora.region)
        assertTrue(lora.compatible(eu))
    }

    @Test
    fun `links in other spellings are read too`() {
        val data = ChannelLink.of(GroupChannel("Crew", key)).substringAfter('#')
        val std = Base64.getEncoder().encodeToString(Base64.getUrlDecoder().decode(data)) // + / and padding
        assertEquals("Crew", ChannelLink.parse("https://meshtastic.org/e/#$std")?.name)
        assertEquals("Crew", ChannelLink.parse("  meshtastic.org/e/#$data\n")?.name)
        assertEquals("Crew", ChannelLink.parse("https://www.meshtastic.org/e/?add=true#$data")?.name)
    }

    @Test
    fun `the public default channel and foreign links are no group`() {
        // Meshtastic's default link: no name, default key (1 byte)
        assertNull(ChannelLink.parse("https://meshtastic.org/e/#CgMSAQESBggBQANIAQ"))
        assertNull(ChannelLink.parse("https://example.com/e/#CgMSAQESBggBQANIAQ"))
        assertNull(ChannelLink.parse("https://meshtastic.org/e/"))
        assertNull(ChannelLink.parse("https://meshtastic.org/e/#!!!"))
        assertNull(ChannelLink.parse(""))
        assertNull(ChannelLink.parse("https://meshtastic.org/e/#" + "A".repeat(5000)))
    }

    @Test
    fun `group names fit Meshtastic's limit`() {
        assertEquals("TET Pyrenä",MeshChannels.sanitizeName("  TET Pyrenäen 2027!  ").also { assertTrue(it.toByteArray().size <= 11) })
        assertEquals("ab-c_d", MeshChannels.sanitizeName("a<b>-c_d"))
        assertEquals("TET ", MeshChannels.typedName("TET "), "typing: the space before the next word stays")
        assertEquals("TET", MeshChannels.sanitizeName("TET "))
        assertNull(MeshChannels.newGroup("!!!", null))
        val g = assertNotNull(MeshChannels.newGroup("Crew", null, SecureRandom()))
        assertEquals(32, g.psk.size)
        assertFalse(g.psk.contentEquals(assertNotNull(MeshChannels.newGroup("Crew", null)).psk), "every group gets its own key")
    }

    @Test
    fun `a group goes into a free slot, or the one that already holds it`() {
        val primary = MeshChannel(0, ChannelRole.PRIMARY, "", byteArrayOf(1))
        val other = MeshChannel(1, ChannelRole.SECONDARY, "Friends", ByteArray(16))
        val free = (2 until 8).map { MeshChannel(it, ChannelRole.DISABLED, "", ByteArray(0)) }
        val g = GroupChannel("Crew", key)
        assertEquals(2, MeshChannels.slotFor(listOf(primary, other) + free, g))
        val joined = MeshChannel(5, ChannelRole.SECONDARY, "Crew", key)
        assertEquals(5, MeshChannels.slotFor(listOf(primary, other, joined), g))
        // an old group of the same name (other key) is replaced, not doubled
        val old = MeshChannel(3, ChannelRole.SECONDARY, "Crew", ByteArray(32))
        assertEquals(3, MeshChannels.slotFor(listOf(primary, other, old), g))
        val full = listOf(primary) + (1 until 8).map { MeshChannel(it, ChannelRole.SECONDARY, "c$it", ByteArray(16)) }
        assertNull(MeshChannels.slotFor(full, g))
        // the node sent no list yet: slot 1
        assertEquals(1, MeshChannels.slotFor(emptyList(), g))
    }

    @Test
    fun `a group already on the node is recognised, also as its primary channel`() {
        val g = GroupChannel("Crew", key)
        assertTrue(MeshChannels.holds(listOf(MeshChannel(0, ChannelRole.PRIMARY, "Crew", key)), g))
        assertTrue(MeshChannels.holds(listOf(MeshChannel(4, ChannelRole.SECONDARY, "Crew", key)), g))
        assertFalse(MeshChannels.holds(listOf(MeshChannel(4, ChannelRole.SECONDARY, "Crew", ByteArray(32))), g), "other key")
        assertFalse(MeshChannels.holds(listOf(MeshChannel(4, ChannelRole.DISABLED, "Crew", key)), g), "slot is off")
    }

    @Test
    fun `the node's channels and radio settings are read`() {
        val ch = MeshProtocol.decodeFromRadio(MeshFrames.channel(2, ChannelRole.SECONDARY, "Crew", key)) as MeshEvent.Channel
        assertEquals(2, ch.channel.index)
        assertEquals(ChannelRole.SECONDARY, ch.channel.role)
        assertTrue(ch.channel.sameGroup(GroupChannel("Crew", key)))
        val off = MeshProtocol.decodeFromRadio(MeshFrames.channel(6, ChannelRole.DISABLED, "", ByteArray(0))) as MeshEvent.Channel
        assertEquals(ChannelRole.DISABLED, off.channel.role)
        assertNull(MeshProtocol.decodeFromRadio(MeshFrames.channel(9, ChannelRole.SECONDARY, "x", key)), "no slot 9")
        val lora = MeshProtocol.decodeFromRadio(MeshFrames.lora(preset = 4, region = 3)) as MeshEvent.Lora
        assertEquals("Medium Fast", lora.settings.presetName)
        assertEquals("EU 868", lora.settings.regionName)
        assertFalse(lora.settings.compatible(eu), "other preset")
        assertFalse(LoraSettings.parse(MeshFrames.loraConfig(region = 1))!!.compatible(eu), "other region")
    }

    @Test
    fun `set_channel goes as admin message to the own node and keeps slot 0 untouched`() {
        val frame = MeshProtocol.setChannel(0x11223344, 3, GroupChannel("Crew", key))
        val packet = ProtoReader(frame).let { r -> r.tag(); r.message() }
        var to = 0
        var port = -1
        var payload = ByteArray(0)
        while (!packet.atEnd) {
            val (f, w) = packet.tag()
            when {
                f == 2 -> to = packet.fixed32()
                f == 4 -> { val d = packet.message(); while (!d.atEnd) { val (ff, ww) = d.tag(); if (ff == 1) port = d.varint().toInt() else if (ff == 2) payload = d.bytes() else d.skip(ww) } }
                else -> packet.skip(w)
            }
        }
        assertEquals(0x11223344, to)
        assertEquals(MeshProtocol.PORT_ADMIN, port)
        val admin = ProtoReader(payload)
        assertEquals(33 to ProtoReader.WIRE_LEN, admin.tag())
        // the Channel inside reads back as the node would send it
        val asFrame = ProtoWriter().bytes(10, admin.bytes()).toByteArray()
        val ch = (MeshProtocol.decodeFromRadio(asFrame) as MeshEvent.Channel).channel
        assertEquals(3, ch.index)
        assertEquals(ChannelRole.SECONDARY, ch.role)
        assertTrue(ch.sameGroup(GroupChannel("Crew", key)))
        // leaving clears the slot
        val cleared = ProtoReader(MeshProtocol.setChannel(1, 3, null)).let { it.tag(); it.message() }
        assertNotNull(cleared)
        runCatching { MeshProtocol.setChannel(1, 0, GroupChannel("Crew", key)) }.let { assertTrue(it.isFailure, "slot 0 is never written") }
    }

    @Test
    fun `group channels are found by name, only with a private key`() {
        val chans = listOf(
            MeshChannel(0, ChannelRole.PRIMARY, "", byteArrayOf(1)),
            MeshChannel(1, ChannelRole.SECONDARY, "Crew", key),
            MeshChannel(2, ChannelRole.SECONDARY, "Open", byteArrayOf(1)),
        )
        assertEquals(1, MeshChannels.find(chans, "Crew")?.index)
        assertNull(MeshChannels.find(chans, "Open"))
        assertNull(MeshChannels.find(chans, null))
        assertEquals(listOf(1), MeshChannels.candidates(chans).map { it.index })
    }
}
