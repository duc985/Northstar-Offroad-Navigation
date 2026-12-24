package app.northstar.core.gpx

import app.northstar.core.GeoPoint
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Waypoints set during a ride recording. GPX wants them before the track, but the track is written point by point – so
 * while recording they are kept in a file beside it, one [line] each (appended right away: a crash loses nothing), and
 * [finish] puts them in their place when the recording is stopped.
 */
object RecordedWaypoints {
    private val LINE = Regex("""<wpt lat="(-?[0-9.]+)" lon="(-?[0-9.]+)">.*</wpt>""")

    /** The file beside [recording]; not a ".gpx", so it never shows up as a recording. */
    fun fileFor(recording: File) = File(recording.parentFile, recording.name + ".wpt")

    /** One waypoint as a single line. */
    fun line(lat: Double, lon: Double, eleM: Double?, timeMs: Long, name: String, description: String): String = buildString {
        append("<wpt lat=\"").append(GpxRecording.fmt(lat, 7)).append("\" lon=\"").append(GpxRecording.fmt(lon, 7)).append("\">")
        if (eleM != null && eleM.isFinite()) append("<ele>").append(GpxRecording.fmt(eleM, 1)).append("</ele>")
        append("<time>").append(Instant.ofEpochMilli(timeMs).truncatedTo(ChronoUnit.SECONDS)).append("</time>")
        append("<name>").append(oneLine(name)).append("</name><desc>").append(oneLine(description)).append("</desc></wpt>\n")
    }

    /** True if [line] is a complete waypoint with a possible position (half a line after a power loss is not). */
    fun isWaypoint(line: String): Boolean = position(line) != null

    /** Positions of the complete waypoints in [lines]. */
    fun positions(lines: Sequence<String>): List<GeoPoint> = lines.mapNotNull(::position).toList()

    private fun position(line: String): GeoPoint? {
        val m = LINE.matchEntire(line) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
        val lon = m.groupValues[2].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
        return GeoPoint(lat, lon)
    }

    /**
     * Ends the unfinished [recording] (complete lines only, see [GpxRecording.repairTail]) and moves its waypoints into
     * it. The finished file replaces the unfinished one in one step, so an interruption leaves the recording as it was.
     * [makeRoom]: on a full storage the last point makes room for the end – a readable recording is worth more than one
     * point. Throws if not even that fits; the recording and its waypoints then stay as they were, to be finished later.
     * [append] is replaced in tests (full storage).
     */
    fun finish(recording: File, makeRoom: Boolean = false, append: (File, String) -> Unit = GpxRecording::append) {
        try {
            end(recording, append)
        } catch (e: IOException) {
            if (!makeRoom) throw e
            GpxRecording.dropLastPoint(recording)
            end(recording, append)
        }
    }

    private fun end(recording: File, append: (File, String) -> Unit) {
        val side = fileFor(recording)
        val waypoints = if (side.exists()) side.readLines().filter(::isWaypoint) else emptyList()
        if (waypoints.isEmpty()) append(recording, GpxRecording.FOOTER) else {
            val tmp = File(recording.parentFile, recording.name + ".tmp")
            try {
                tmp.bufferedWriter().use { out ->
                    var placed = false
                    recording.forEachLine { l ->
                        if (!placed && l.startsWith("<trk>")) { waypoints.forEach { out.append(it).append('\n') }; placed = true }
                        out.append(l).append('\n')
                    }
                    check(placed) { "no track in ${recording.name}" }
                    out.append(GpxRecording.FOOTER)
                }
                // Not File.renameTo: on Windows it never replaces an existing file
                Files.move(tmp.toPath(), recording.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                // E.g. no room for a second copy: waypoints after the track – every reader takes that too
                tmp.delete()
                append(recording, "</trkseg></trk>\n" + waypoints.joinToString("\n", postfix = "\n") + "</gpx>\n")
            }
        }
        side.delete()
    }

    private fun oneLine(s: String) = GpxRecording.escape(s.replace(Regex("\\s+"), " "))
}
