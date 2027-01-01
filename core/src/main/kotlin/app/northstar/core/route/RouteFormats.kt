package app.northstar.core.route

import app.northstar.core.gpx.TrackPoint
import app.northstar.core.json.Json
import app.northstar.core.json.arr
import app.northstar.core.json.num
import app.northstar.core.json.obj
import app.northstar.core.json.str
import app.northstar.core.search.NamedPlace
import kotlin.math.abs

/** Most points a route may have (a long route from a router has some 10 000; more means a broken answer). */
const val MAX_ROUTE_POINTS = 500_000

/** A router said no (no route, bad key, limit reached …) – [message] is shown to the rider. */
class RoutingException(
    message: String, cause: Throwable? = null,
    /** The router gave up on the distance: another router may still find the route. */
    val tooFar: Boolean = false,
    /** Routing files this route needs and the device doesn't have. */
    val missingFiles: List<String> = emptyList(),
) : Exception(message, cause)

/** Reads coordinate arrays [[lon, lat(, ele)], …] (GeoJSON order) – invalid points are dropped. */
internal fun readLonLat(coords: List<*>?): List<TrackPoint> {
    coords ?: return emptyList()
    if (coords.size > MAX_ROUTE_POINTS) throw RoutingException("Route too long")
    val out = ArrayList<TrackPoint>(coords.size)
    for (c in coords) {
        val a = c as? List<*> ?: continue
        val lon = a.getOrNull(0) as? Double ?: continue
        val lat = a.getOrNull(1) as? Double ?: continue
        if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
        out += TrackPoint(lat, lon, TrackPoint.plausibleElevation(a.getOrNull(2) as? Double))
    }
    return out
}

/** Answers of the GraphHopper Directions API (route and geocode). */
object GraphHopperFormat {
    /** GraphHopper profile for a [RouteProfile] – the free plan has car, bike and foot only, so all offroad levels are one here. */
    fun profile(p: RouteProfile) = when (p) {
        RouteProfile.ROAD -> "car"
        RouteProfile.OFFROAD_LIGHT, RouteProfile.OFFROAD, RouteProfile.OFFROAD_HARD -> "bike"
    }

    /** Route from a `/route` answer with `points_encoded=false` and instructions. */
    fun parseRoute(text: String): Route = parseRoutes(text).first()

    /** All routes of the answer, the best one first. */
    fun parseRoutes(text: String): List<Route> {
        val paths = Json.parse(text).arr("paths").orEmpty().take(MAX_PATHS)
        if (paths.isEmpty()) throw RoutingException(errorMessage(text) ?: "No route found")
        return paths.map(::route)
    }

    private const val MAX_PATHS = 5

    private fun route(path: Any?): Route {
        val points = readLonLat(path.obj("points").arr("coordinates"))
        if (points.size < 2) throw RoutingException("No route found")
        val steps = path.arr("instructions").orEmpty().mapNotNull { ins ->
            val sign = ins.num("sign")?.toInt() ?: return@mapNotNull null
            val m = maneuver(sign) ?: return@mapNotNull null
            val at = ((ins as? Map<*, *>)?.get("interval") as? List<*>)?.firstOrNull() as? Double ?: return@mapNotNull null
            RouteStep(
                at.toInt().coerceIn(0, points.lastIndex), m,
                ins.str("street_name")?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
                ins.num("exit_number")?.toInt()?.takeIf { it in 1..20 },
            )
        }
        return Route(points, steps, path.num("time")?.let { it / 1000.0 })
    }

    /** Instruction "sign" → maneuver; null = nothing to show (via point, leaving a roundabout). */
    fun maneuver(sign: Int): Maneuver? = when (sign) {
        -98, -8, 8 -> Maneuver.UTURN
        -7 -> Maneuver.KEEP_LEFT
        -3 -> Maneuver.SHARP_LEFT
        -2 -> Maneuver.LEFT
        -1 -> Maneuver.SLIGHT_LEFT
        0 -> Maneuver.CONTINUE
        1 -> Maneuver.SLIGHT_RIGHT
        2 -> Maneuver.RIGHT
        3 -> Maneuver.SHARP_RIGHT
        4 -> Maneuver.ARRIVE
        6 -> Maneuver.ROUNDABOUT
        7 -> Maneuver.KEEP_RIGHT
        else -> null // 5 via point, -6 leave roundabout, unknown future signs
    }

    /** Places from a `/geocode` answer. */
    fun parseGeocode(text: String): List<NamedPlace> {
        val root = Json.parse(text)
        return root.arr("hits").orEmpty().take(50).mapNotNull { h ->
            val p = h.obj("point") ?: return@mapNotNull null
            val lat = p.num("lat") ?: return@mapNotNull null
            val lon = p.num("lng") ?: return@mapNotNull null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
            val name = h.str("name")?.trim().orEmpty()
            val street = h.str("street")?.trim()
            val number = (h.str("housenumber") ?: h.str("house_number"))?.trim()
            val city = h.str("city")?.trim()
            val title = when {
                street != null && number != null && (name.isEmpty() || name == street) -> "$street $number"
                name.isNotEmpty() -> name
                street != null -> street
                else -> return@mapNotNull null
            }
            val detail = listOfNotNull(
                street?.takeIf { it != title && !title.startsWith(it) }?.let { if (number != null) "$it $number" else it },
                h.str("postcode")?.trim(), city?.takeIf { it != title }, h.str("country")?.trim(),
            ).filter { it.isNotEmpty() }.distinct().joinToString(", ")
            NamedPlace(title.take(100), detail.take(120).ifEmpty { h.str("osm_value") ?: "place" }, lat, lon)
        }
    }

    /** The "message" of an error answer, if the text is one. */
    fun errorMessage(text: String): String? =
        runCatching { Json.parse(text).str("message") }.getOrNull()?.take(200)

    /** The service refused a custom model ([RouteAvoid]) because of the key's free plan: "Free packages cannot use flexible mode". */
    fun needsPaidPlan(message: String?): Boolean = message?.contains("flexible mode", ignoreCase = true) == true
}

/** GeoJSON answer of BRouter (`trackFormat=json`) with voice hints. */
object BRouterFormat {
    fun parse(text: String): Route {
        val t = text.trimStart()
        // BRouter answers errors as plain text
        if (!t.startsWith("{")) throw error(t)
        val feature = Json.parse(t).arr("features")?.firstOrNull() ?: throw RoutingException(NO_ROUTE)
        val points = readLonLat(feature.obj("geometry").arr("coordinates"))
        if (points.size < 2) throw RoutingException(NO_ROUTE)
        val props = feature.obj("properties")
        val steps = props.arr("voicehints").orEmpty().mapNotNull { h ->
            val a = h as? List<*> ?: return@mapNotNull null
            val idx = (a.getOrNull(0) as? Double)?.toInt() ?: return@mapNotNull null
            val cmd = (a.getOrNull(1) as? Double)?.toInt() ?: return@mapNotNull null
            val exit = (a.getOrNull(2) as? Double)?.toInt()?.let(::abs)?.takeIf { it in 1..20 }
            val m = maneuver(cmd) ?: return@mapNotNull null
            RouteStep(idx.coerceIn(0, points.lastIndex), m, exit = if (m == Maneuver.ROUNDABOUT) exit else null)
        }
        // Properties are written as strings ("total-time": "1234")
        val time = (props?.get("total-time") as? String)?.toDoubleOrNull() ?: props.num("total-time")
        return Route(points, steps, time?.takeIf { it > 0 })
    }

    private const val NO_ROUTE = "BRouter: no route – destination very close, or not reachable on roads this profile allows (try the other profile)"

    /** The routing file BRouter's error [text] asks for; null = another error. */
    fun missingTile(text: String): String? =
        Regex("""datafile\s+(\S+)\.rd5\s+not found""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)

    /** BRouter has no fixed limit in km: it gives up when the time or the memory for one route is used up. */
    fun isTooFar(text: String): Boolean = TOO_FAR_ERRORS.any { it in text.lowercase() }

    private val TOO_FAR_ERRORS = listOf("operation killed", "timeout", MEMORY_LIMIT)
    /** BRouter's own words when a route needs more memory than it may use. */
    const val MEMORY_LIMIT = "memory limit reached"

    /** BRouter's plain-text error as an exception for the rider. */
    fun error(text: String) = RoutingException(errorText(text), tooFar = isTooFar(text))

    /** BRouter's plain-text errors in words the rider can act on; unknown ones are shown as they are. */
    fun errorText(text: String): String {
        val t = text.trim()
        val l = t.lowercase()
        missingTile(t)?.let { return "Offline routing: routing files for this route are missing ($it)" }
        return when {
            l.isEmpty() -> "BRouter: no answer"
            "from-position not mapped" in l -> "BRouter: no road near your position for this profile (or its routing file is missing)"
            "to-position not mapped" in l || "via-position not mapped" in l ->
                "BRouter: no road near the destination for this profile (or its routing file is missing)"
            "island" in l -> "BRouter: destination is cut off from your position for this profile – try the other profile"
            "last wpt in restricted area" in l -> "The destination is in the closed stretch"
            "wpt in restricted area" in l -> "Your position is in the closed stretch"
            isTooFar(l) -> "Destination too far for offline routing – use Online"
            else -> "BRouter: ${t.take(200)}"
        }
    }

    /** JSON command index of a voice hint (BRouter Formatter.getJsonCommandIndex) → maneuver; null = nothing to show. */
    fun maneuver(cmd: Int): Maneuver? = when (cmd) {
        1 -> Maneuver.CONTINUE
        2 -> Maneuver.LEFT
        3 -> Maneuver.SLIGHT_LEFT
        4 -> Maneuver.SHARP_LEFT
        5 -> Maneuver.RIGHT
        6 -> Maneuver.SLIGHT_RIGHT
        7 -> Maneuver.SHARP_RIGHT
        8, 17 -> Maneuver.KEEP_LEFT
        9, 18 -> Maneuver.KEEP_RIGHT
        10, 11, 15 -> Maneuver.UTURN
        13, 14 -> Maneuver.ROUNDABOUT
        else -> null // 12 off route, 16 beeline
    }
}
