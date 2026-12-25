package app.northstar.core.gpx

/**
 * The two halves of a GPX file as the GPX page lists them: its tracks and its waypoints (POIs). Deleting one of them
 * must not take the other along, so it is only left out of the list ([without]) and remembered as removed ([key]);
 * the file itself stays whole. That way nothing is lost in the sync folder either: a later rename or edited POI writes
 * the complete file back there.
 */
enum class GpxPart(private val tag: String) {
    TRACKS("tracks"), POIS("poi");

    /** Entry in the set of removed parts for the file [fileName]. */
    fun key(fileName: String) = "$fileName#$tag"

    private fun isIn(gpx: GpxFile) = if (this == TRACKS) gpx.tracks.isNotEmpty() else gpx.waypoints.isNotEmpty()

    /** True if [gpx] holds this part and nothing else: deleting it means deleting the file. */
    fun isAllOf(gpx: GpxFile) = entries.none { it != this && it.isIn(gpx) }

    /** [gpx] without this part. */
    fun without(gpx: GpxFile): GpxFile =
        if (this == TRACKS) gpx.copy(tracks = emptyList()) else gpx.copy(waypoints = emptyList())
}
