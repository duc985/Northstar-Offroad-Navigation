package app.northstar.map

/**
 * Which downloaded elevation tiles belong to which map – and which to none (left over from a removed map).
 * [maps]: map title → the tiles its area needs; [tiles]: downloaded tile → bytes. A tile under two maps (border
 * regions) counts for both.
 */
class TerrainUsage(maps: List<Pair<String, List<String>>>, tiles: Map<String, Long>, usgs: Set<String> = emptySet()) {
    /** [usgs]: how many of the tiles there came from USGS 3DEP. */
    class ForMap(val name: String, val have: Int, val needed: Int, val bytes: Long, val usgs: Int = 0)

    val perMap: List<ForMap> = maps.filter { it.second.isNotEmpty() }.map { (name, need) ->
        val have = need.distinct().filter { it in tiles }
        ForMap(name, have.size, need.distinct().size, have.sumOf { tiles.getValue(it) }, have.count { it in usgs })
    }

    /** Tiles no map needs, with their size. */
    val unused: Map<String, Long> = maps.flatMapTo(HashSet()) { it.second }.let { needed -> tiles.filterKeys { it !in needed } }
}
