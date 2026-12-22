package app.northstar.core.overlay

import app.northstar.core.json.Json
import app.northstar.core.publiclands.LatLonBox

/** What the lines of a pack say – decides legend and warning, so a plain road network never looks like a permission. */
enum class OverlayKind(val key: String) {
    /** Published rights of way for motor vehicles (e.g. UK byways open to all traffic). */
    RIGHTS("rights"),

    /** Where roads and tracks are, nothing about whether they may be ridden. */
    NETWORK("network"),
}

/** One regional tile overlay: an MBTiles file with transparent PNG tiles and what the rider has to know about it. */
data class OverlayPack(
    /** Stable key: file name and setting – never change it. */
    val key: String,
    val title: String,
    val region: String,
    val kind: OverlayKind,
    /** Zoom levels in the file; above [maxZoom] the tiles are scaled up, below [minZoom] nothing is drawn. */
    val minZoom: Int,
    val maxZoom: Int,
    /** Pixel width of one tile image. */
    val tilePx: Int,
    val bytes: Long,
    val sha256: String,
    val bounds: LatLonBox,
    val source: String,
    /** Date of the data, as the authority states it. */
    val dataDate: String,
    val license: String,
    /** Attribution text the license asks for. */
    val attribution: String,
    /** Line color as 0xAARRGGBB, for the legend. */
    val color: Int,
    /** What the line is, for the legend. */
    val lineLabel: String,
    /** What is missing or was left out of the data, shown with the warning; empty = nothing to say. */
    val note: String,
    /** A line inside the pack for a simulated ride (test packs only), latitude/longitude; empty = none. */
    val demo: List<Pair<Double, Double>>,
) {
    /** Zoom level whose tiles are drawn at [mapZoom]; null = nothing. */
    fun sourceZoom(mapZoom: Int): Int? = if (mapZoom < minZoom) null else minOf(mapZoom, maxZoom)
}

/**
 * The list of packs (`manifest.json`). Packs are meant to come from a download later, so nothing in it is trusted:
 * every value is checked, anything unexpected throws [IllegalArgumentException].
 */
object OverlayManifest {
    const val VERSION = 1
    const val MAX_PACKS = 500
    const val MAX_PACK_BYTES = 2_000_000_000L
    private const val MAX_DEMO = 2_000
    private val KEY = Regex("[a-z0-9][a-z0-9_-]{0,39}")
    private val SHA = Regex("[0-9a-f]{64}")

    fun parse(text: String): List<OverlayPack> {
        val root = Json.parse(text).obj("manifest")
        require(root.int("version", 1..1_000) == VERSION) { "unknown manifest version" }
        val list = root["packs"] as? List<*> ?: throw IllegalArgumentException("no packs")
        require(list.size <= MAX_PACKS) { "too many packs" }
        val packs = list.map { pack(it.obj("pack")) }
        require(packs.distinctBy { it.key }.size == packs.size) { "pack key twice" }
        return packs
    }

    private fun pack(o: Map<*, *>): OverlayPack {
        val minZoom = o.int("minZoom", 0..18)
        val b = (o["bounds"] as? List<*>)?.map { it as? Double ?: throw IllegalArgumentException("bad bounds") }
        require(b != null && b.size == 4 && b[0] in -90.0..90.0 && b[2] in b[0]..90.0 && b[1] in -180.0..180.0 && b[3] in b[1]..180.0) { "bad bounds" }
        val kind = o.text("kind", 20)
        return OverlayPack(
            key = o.text("key", 40).also { require(KEY.matches(it)) { "bad key" } },
            title = o.text("title", 80), region = o.text("region", 80),
            kind = requireNotNull(OverlayKind.entries.firstOrNull { it.key == kind }) { "unknown kind" },
            minZoom = minZoom, maxZoom = o.int("maxZoom", minZoom..18),
            tilePx = o.int("tilePx", 256..1024),
            bytes = o.number("bytes").also { require(it in 1.0..MAX_PACK_BYTES.toDouble()) { "bad size" } }.toLong(),
            sha256 = o.text("sha256", 64).also { require(SHA.matches(it)) { "bad checksum" } },
            bounds = LatLonBox(b[0], b[1], b[2], b[3]),
            source = o.text("source", 200), dataDate = o.text("dataDate", 40),
            license = o.text("license", 200), attribution = o.text("attribution", 1_000),
            color = o.text("color", 7).let { c ->
                require(Regex("#[0-9A-Fa-f]{6}").matches(c)) { "bad color" }
                (0xFF000000L or c.substring(1).toLong(16)).toInt()
            },
            lineLabel = o.text("lineLabel", 80),
            note = if (o["note"] == null) "" else o.text("note", 400),
            demo = demo(o["demo"]),
        )
    }

    private fun demo(v: Any?): List<Pair<Double, Double>> {
        if (v == null) return emptyList()
        require(v is List<*> && v.size <= MAX_DEMO) { "bad demo line" }
        return v.map { p ->
            val lat = (p as? List<*>)?.getOrNull(0) as? Double; val lon = (p as? List<*>)?.getOrNull(1) as? Double
            require(lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) { "bad demo point" }
            lat to lon
        }
    }

    private fun Any?.obj(what: String): Map<*, *> = this as? Map<*, *> ?: throw IllegalArgumentException("$what is no object")
    private fun Map<*, *>.number(name: String): Double =
        (this[name] as? Double)?.takeIf { it.isFinite() } ?: throw IllegalArgumentException("$name is missing")
    private fun Map<*, *>.int(name: String, range: IntRange): Int {
        val d = number(name)
        require(d % 1.0 == 0.0 && d >= range.first && d <= range.last) { "$name out of range" }
        return d.toInt()
    }
    private fun Map<*, *>.text(name: String, max: Int): String {
        val s = this[name] as? String
        require(!s.isNullOrBlank() && s.length <= max) { "$name is missing or too long" }
        return s
    }
}

/** Checks a tile image from a pack before Android decodes it: a PNG of the expected size, nothing that needs much memory. */
object OverlayTile {
    const val MAX_BYTES = 1_000_000
    private val HEAD = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52)

    fun isValid(bytes: ByteArray, tilePx: Int): Boolean {
        if (bytes.size !in 45..MAX_BYTES) return false
        for (i in HEAD.indices) if (bytes[i] != HEAD[i]) return false
        return int(bytes, 16) == tilePx && int(bytes, 20) == tilePx
    }

    private fun int(b: ByteArray, at: Int) =
        (b[at].toInt() and 255 shl 24) or (b[at + 1].toInt() and 255 shl 16) or (b[at + 2].toInt() and 255 shl 8) or (b[at + 3].toInt() and 255)
}
