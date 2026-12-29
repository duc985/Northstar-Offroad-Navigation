package app.northstar.core.fuzz

import app.northstar.core.GeoPoint
import app.northstar.core.mesh.ChannelLink
import app.northstar.core.mesh.ChannelRole
import app.northstar.core.mesh.GroupRide
import app.northstar.core.mesh.LoraSettings
import app.northstar.core.mesh.MeshChannels
import app.northstar.core.mesh.MeshEvent
import app.northstar.core.mesh.MeshFrames
import app.northstar.core.mesh.MeshProtocol
import app.northstar.core.mesh.QuickStatus
import app.northstar.core.mesh.RiderViews
import kotlin.test.Test
import kotlin.test.fail

/**
 * Meshtastic packets come over the air from anyone on the channel: a broken or hostile frame must be ignored, never
 * crash the reader or put nonsense on the map. Iterations: `-Dfuzz.iterations=…`.
 */
class MeshFuzzTest {
    private val iterations = (System.getProperty("fuzz.iterations")?.toIntOrNull() ?: 300) * 10

    @Test
    fun `mutated frames are ignored or shown sensibly, never crash`() {
        val p = GeoPoint(46.2, 14.3)
        val seeds = listOf(
            MeshFrames.myInfo(1),
            MeshFrames.nodeInfo(0xa3f9b2c1.toInt(), "Tom Rally", "TOM", p, 77, 1_800_000_000),
            MeshFrames.positionPacket(7, p, -20),
            MeshFrames.textPacket(9, QuickStatus.HELP.message()),
            MeshFrames.textPacket(9, "Breakdown / help! 30.12345, -40.54321 (3 h 20 min old, may be far off) [ns:sos]"),
            MeshFrames.telemetryPacket(9, 55),
            MeshFrames.waypointPacket(9, 3, p, "Meeting point"),
        )
        val failures = mutableListOf<String>()
        val ride = GroupRide { 1_800_000_000_000L }
        for (iteration in 0 until iterations) {
            val input = Mutator(iteration.toLong()).mutate(seeds[iteration % seeds.size])
            runCatching {
                val e = MeshProtocol.decodeFromRadio(input) ?: return@runCatching
                ride.onEvent(e)
                for (v in RiderViews.of(ride.riders(), emptyList(), p, false, 1_800_000_000_000L)) {
                    v.rider.position?.let { check(it.lat in -90.0..90.0 && it.lon in -180.0..180.0) }
                    v.distanceM?.let { check(it.isFinite() && it >= 0) { "distance $it" } }
                    check(v.label.length <= MeshProtocol.MAX_TEXT) { "label too long" }
                    check(v.label.none { Character.isISOControl(it) }) { "control character in label" }
                    v.rider.battery?.let { check(it in 0..101) { "battery $it" } }
                }
                ride.meetingPoints()
            }.exceptionOrNull()?.let { failures += "iteration $iteration: ${it::class.simpleName}: ${it.message?.take(160)}" }
        }
        if (failures.isNotEmpty()) fail("${failures.size} of $iterations inputs failed:\n" + failures.take(15).joinToString("\n"))
    }

    /** Channel links come from QR codes and messages: anything goes, nothing may crash or yield a broken group. */
    @Test
    fun `mutated channel links and channel frames never crash`() {
        val group = MeshChannels.newGroup("TET Pyren", LoraSettings.parse(MeshFrames.loraConfig()))!!
        val seeds = listOf(
            ChannelLink.of(group).substringAfter('#').let { java.util.Base64.getUrlDecoder().decode(it) },
            MeshFrames.channel(1, ChannelRole.SECONDARY, "TET", ByteArray(32) { it.toByte() }),
            MeshFrames.lora(),
        )
        val failures = mutableListOf<String>()
        for (iteration in 0 until iterations) {
            val input = Mutator(iteration.toLong()).mutate(seeds[iteration % seeds.size])
            runCatching {
                // as a link (QR code) …
                val link = "https://meshtastic.org/e/?add=true#" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(input)
                ChannelLink.parse(link)?.let { g ->
                    check(g.name.isNotEmpty() && g.name.toByteArray().size <= MeshChannels.MAX_NAME_BYTES) { "name ${g.name}" }
                    check(g.psk.size == 16 || g.psk.size == 32) { "psk ${g.psk.size}" }
                    check(g.name.none { Character.isISOControl(it) }) { "control character in name" }
                }
                // … and as a frame from the node
                when (val e = MeshProtocol.decodeFromRadio(input)) {
                    is MeshEvent.Channel -> check(e.channel.index in 0 until MeshChannels.SLOTS && e.channel.psk.size <= 32)
                    else -> {}
                }
                // raw text instead of a link
                ChannelLink.parse(String(input, Charsets.ISO_8859_1))
            }.exceptionOrNull()?.let { failures += "iteration $iteration: ${it::class.simpleName}: ${it.message?.take(160)}" }
        }
        if (failures.isNotEmpty()) fail("${failures.size} of $iterations inputs failed:\n" + failures.take(15).joinToString("\n"))
    }
}
