package app.northstar.core.download

/**
 * Which elevation tiles a map area needs and which are still missing – SRTM everywhere, and with "USGS 3DEP"
 * switched on the US tiles from 3DEP ([Usgs3dep]), including Alaska north of SRTM's 60°N.
 */
object TerrainTiles {
    /** Estimated download per tile (bytes): SRTM .hgt.gz, 3DEP 1" GeoTIFF. */
    const val SRTM_BYTES = 9_000_000L
    const val USGS_BYTES = 60_000_000L

    /** Tiles of the bounding box minLat, minLon, maxLat, maxLon. */
    fun forBounds(b: DoubleArray, usgs: Boolean): List<String> {
        val srtm = DemTiles.tilesFor(b[0], b[1], b[2], b[3])
        return if (usgs) srtm + Usgs3dep.tilesBeyondSrtm(b[0], b[1], b[2], b[3]) else srtm
    }

    /**
     * Tiles still to download: not there at all, or – with [usgs] – a US tile that 3DEP has not been tried for yet
     * ([usgsDone]: stored from 3DEP or known to have no 3DEP data).
     */
    fun missing(tiles: Collection<String>, have: Set<String>, usgsDone: Set<String>, usgs: Boolean): List<String> =
        tiles.distinct().filter { it !in have || (usgs && wantsUsgs(it) && it !in usgsDone) }

    fun wantsUsgs(tile: String) = Usgs3dep.covers(tile)

    /** Rough download size of [missing] tiles. */
    fun estimateBytes(missing: Collection<String>, usgs: Boolean): Long =
        missing.sumOf { if (usgs && wantsUsgs(it)) USGS_BYTES else SRTM_BYTES }
}
