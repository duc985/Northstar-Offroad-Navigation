package app.northstar.core.fixtures

import app.northstar.core.gpx.GpxFile
import app.northstar.core.gpx.GpxParser
import app.northstar.core.gpx.Track
import app.northstar.core.json.Json
import app.northstar.core.nav.MapNode
import app.northstar.core.nav.MapWay
import app.northstar.core.publiclands.TileKey
import java.io.InputStream
import kotlin.test.assertNotNull

/** The checked-in synthetic files, see core/src/test/resources/fixtures/README.md. */
object Fixtures {
    fun open(name: String): InputStream = assertNotNull(javaClass.getResourceAsStream("/fixtures/$name"), "fixture $name")
    fun text(name: String): String = open(name).use { it.readBytes().decodeToString() }

    fun loopFile(): GpxFile = open("loop.gpx").use { GpxParser.parse(it, "loop") }
    fun loop(): Track = loopFile().tracks.single()

    fun mapWays(): List<MapWay> = list("ways").map { w ->
        val points = (w["points"] as List<*>).map { it as List<*> }
        MapWay(DoubleArray(points.size) { points[it][0] as Double }, DoubleArray(points.size) { points[it][1] as Double }, tags(w))
    }

    fun mapNodes(): List<MapNode> = list("nodes").map { n -> (n["at"] as List<*>).let { MapNode(it[0] as Double, it[1] as Double, tags(n)) } }

    /** The byways tiles: key → PNG. */
    fun bywayTiles(): Map<TileKey, ByteArray> = TILES.associateWith { k -> open("byways/tile-${k.z}-${k.x}-${k.y}.png").use { it.readBytes() } }

    private val TILES = listOf(TileKey(14, 6826, 7734), TileKey(14, 6827, 7733), TileKey(14, 6827, 7734))
    private fun list(name: String) = ((Json.parse(text("loop-map.json")) as Map<*, *>)[name] as List<*>).map { it as Map<*, *> }
    private fun tags(o: Map<*, *>) = (o["tags"] as Map<*, *>).entries.associate { it.key as String to it.value as String }
}
