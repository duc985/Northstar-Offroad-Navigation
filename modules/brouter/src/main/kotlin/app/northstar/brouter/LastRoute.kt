package app.northstar.brouter

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import btools.router.OsmNodeNamed
import btools.router.OsmTrack
import btools.router.RoutingContext
import java.io.File

/**
 * The last route in BRouter's own format, in a file because Android may end the routing process between two requests.
 * There is one file, named after the [profile] it was computed with. [segments]: folder with the routing files.
 */
internal class LastRoute(private val work: File, private val profile: String, private val segments: File) {
    private val file = File(work, PREFIX + profile)

    /**
     * The file if it helps BRouter with a request: same destination, profile and closed places, routing files unchanged since, and
     * [from] not far from it. Farther away a new search is faster, and the rider may have gone somewhere else meanwhile.
     */
    fun usable(to: OsmNodeNamed, context: RoutingContext, from: GeoPoint): File? {
        val writtenMs = file.lastModified()
        if (writtenMs == 0L || segments.listFiles { f -> f.name.endsWith(".rd5") }.orEmpty().any { it.lastModified() > writtenMs }) return null
        // BRouter checks the destination, the profile and the closed places itself and gives null if they differ
        val track = OsmTrack.readBinary(file.path, to, context.nogoChecksums, context.profileTimestamp, null) ?: return null
        return file.takeIf { track.nodes.any { distanceMeters(from, GeoPoint(it.iLat / 1e6 - 90, it.iLon / 1e6 - 180)) <= NEAR_M } }
    }

    /** Only makes the next route faster: no error when it can't be written. */
    fun store(track: OsmTrack) {
        val part = File(work, "route.part")
        // "Dirty" makes BRouter search on until the best route is sure. Else it stops soon after it has met the last one and
        // follows that to the end, which was 15 km too long in a test: back onto a motorway the rider had just left
        track.isDirty = true
        // Whole or not at all: BRouter would take half a file for a short route
        val ok = runCatching { track.writeBinary(part.path) }.isSuccess
        forget()
        if (!ok || !part.renameTo(file)) part.delete()
    }

    fun forget() { work.listFiles { f -> f.name.startsWith(PREFIX) }?.forEach { it.delete() } }

    private companion object {
        const val PREFIX = "last-"
        const val NEAR_M = 3_000.0
    }
}
