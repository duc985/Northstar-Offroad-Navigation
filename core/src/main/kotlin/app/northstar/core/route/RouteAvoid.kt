package app.northstar.core.route

import app.northstar.core.GeoPoint
import app.northstar.core.search.SearchCategory
import java.util.Locale
import kotlin.math.cos

/**
 * What the rider wants to keep off ("Avoid motorways", "Avoid toll roads", "Avoid bad ways"). Avoided means strongly
 * penalised, not forbidden: when there is no other way (a motorway-only bridge, a toll tunnel) the router still uses it,
 * rather than finding no route at all. [blocked]: a closed road ([RoadBlock]), for the route under way only. [curvy]: "Prefer
 * curvy roads", which keeps off straight ones.
 */
data class RouteAvoid(
    val motorways: Boolean = false, val tolls: Boolean = false, /** Very rough ways, as far as the map knows. */ val badWays: Boolean = false,
    val blocked: List<GeoPoint> = emptyList(), val curvy: Boolean = false,
) {
    val any: Boolean get() = motorways || tolls || badWays || curvy || blocked.isNotEmpty()

    /** Short text for the rider ("no motorways · no tolls"); empty when nothing is chosen. */
    val label: String
        get() = listOfNotNull("no motorways".takeIf { motorways }, "no tolls".takeIf { tolls }, "no bad ways".takeIf { badWays }, "curvy".takeIf { curvy }).joinToString(" · ")

    /** The rider's lasting choice, without what is closed today. */
    val choice: RouteAvoid get() = copy(blocked = emptyList())

    /** For the way to a place of [kind] ([app.northstar.core.search.NamedPlace.kind]): to a fuel station never the long way round. */
    fun toward(kind: String): RouteAvoid = if (kind == SearchCategory.FUEL.kind) copy(curvy = false) else this

    /** [label] before the route to a place of [kind]: says so when the rider's "curvy" doesn't count there. */
    fun labelToward(kind: String): String = toward(kind).let { if (it == this) label else listOf(it.label, "not curvy to fuel").filter(String::isNotEmpty).joinToString(" · ") }

    companion object {
        val NONE = RouteAvoid()
    }
}

/** Northstar's own BRouter profiles (assets/brouter) with the rider's [RouteAvoid] switched in. */
object BRouterProfiles {
    const val MOTORWAYS_OFF = "assign avoid_motorways = false"
    const val TOLLS_OFF = "assign avoid_toll = false"
    const val BAD_WAYS_OFF = "assign avoid_bad_ways = false"
    const val CURVY_OFF = "assign curvy = false"
    /** BRouter makes its path model from this line (modules/brouter btools.router.CurvyModel); without it only tags count, never the shape of a road. */
    const val CURVY_MODEL = "---model:btools.router.CurvyModel"
    /** Medium, as the offroad profile declares it. */
    const val LEVEL = "assign offroad_level = 2"

    /** Name of the profile's file in assets/brouter. */
    fun file(kind: RouteProfile): String = if (kind.offroad) "northstar-offroad.brf" else "northstar-road.brf"

    /**
     * [profile] text of [file] with the offroad level of [kind] and the avoid switches set. The profiles declare the switches
     * as `false` in their global context; a profile without them is a broken asset, so this fails loudly instead of ignoring
     * the rider's choice.
     */
    fun apply(profile: String, kind: RouteProfile, avoid: RouteAvoid): String {
        require(MOTORWAYS_OFF in profile && TOLLS_OFF in profile && BAD_WAYS_OFF in profile && CURVY_OFF in profile) { "BRouter profile lacks the avoid switches" }
        require((LEVEL in profile) == kind.offroad) { "not the BRouter profile for $kind" }
        var text = when (kind) {
            RouteProfile.OFFROAD_LIGHT -> profile.replace(LEVEL, "assign offroad_level = 1")
            RouteProfile.OFFROAD_HARD -> profile.replace(LEVEL, "assign offroad_level = 3")
            RouteProfile.ROAD, RouteProfile.OFFROAD -> profile
        }
        if (avoid.badWays) text = text.replace(BAD_WAYS_OFF, "assign avoid_bad_ways = true")
        if (avoid.motorways) text = text.replace(MOTORWAYS_OFF, "assign avoid_motorways = true")
        if (avoid.tolls) text = text.replace(TOLLS_OFF, "assign avoid_toll = true")
        if (avoid.curvy) text = CURVY_MODEL + "\n" + text.replace(CURVY_OFF, "assign curvy = true")
        return text
    }
}

/** Requests to the GraphHopper Directions API. */
object GraphHopperRequest {
    /** Priority factor for avoided roads: GraphHopper advises 0.01 instead of 0 so a route is still found. */
    private const val AVOID_PRIORITY = "0.01"

    /** GraphHopper's own advice for curvy roads (custom_models/curvature.json): "curvature" is the straight line between two junctions as a share of the road, 1 = straight. */
    private const val STRAIGHT = "curvature >= 0.98"
    private const val STRAIGHT_PRIORITY = "0.4"

    /** Parameters for a second route on other roads, in the query as well as in the body. */
    val OTHERS = listOf("algorithm" to "alternative_route", "alternative_route.max_paths" to "2")

    /**
     * JSON body for `POST /route` with a custom model that keeps off what [avoid] names (flexible mode,
     * `ch.disable`). Answer format as the GET request: `points_encoded=false`, instructions on.
     */
    fun routeBody(from: GeoPoint, to: GeoPoint, profile: RouteProfile, avoid: RouteAvoid, /** With a second way to choose from. */ others: Boolean = false): String {
        val areas = avoid.blocked.chunked((avoid.blocked.size + MAX_AREAS - 1) / MAX_AREAS + 1).map { it.first() }
        val rules = buildList {
            if (avoid.motorways) add("road_class == MOTORWAY")
            if (avoid.tolls) add("toll == ALL")
            if (avoid.badWays) add("smoothness == VERY_BAD || smoothness == HORRIBLE || smoothness == VERY_HORRIBLE || smoothness == IMPASSABLE")
            for (i in areas.indices) add("in_blocked$i")
        }.map { it to AVOID_PRIORITY }.plus(listOfNotNull((STRAIGHT to STRAIGHT_PRIORITY).takeIf { avoid.curvy }))
            .joinToString(",") { (condition, priority) -> """{"if":"$condition","multiply_by":"$priority"}""" }
        return buildString {
            append("""{"points":[""").append(lonLat(from)).append(',').append(lonLat(to)).append("],")
            append(""""profile":"""").append(GraphHopperFormat.profile(profile)).append("\",")
            append(""""locale":"en","instructions":true,"calc_points":true,"points_encoded":false,"elevation":false,""")
            if (others) append(OTHERS.joinToString("") { (k, v) -> """"$k":${v.toIntOrNull() ?: "\"$v\""},""" })
            append(""""ch.disable":true,"custom_model":{"priority":[""").append(rules).append(']')
            if (areas.isNotEmpty()) append(""","areas":{"type":"FeatureCollection","features":[""").append(areas.withIndex().joinToString(",") { (i, p) -> square(i, p) }).append("]}")
            append("}}")
        }
    }

    /** A road that crosses it anywhere counts as blocked from junction to junction, so a few of them do. */
    private fun square(i: Int, p: GeoPoint): String {
        val dLat = RoadBlock.RADIUS_M / 111_195.0; val dLon = dLat / cos(Math.toRadians(p.lat))
        val ring = listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1, -1 to -1).joinToString(",") { (x, y) -> lonLat(GeoPoint(p.lat + y * dLat, p.lon + x * dLon)) }
        return """{"type":"Feature","id":"blocked$i","properties":{},"geometry":{"type":"Polygon","coordinates":[[$ring]]}}"""
    }

    private const val MAX_AREAS = 10

    private fun lonLat(p: GeoPoint) = String.format(Locale.US, "[%.6f,%.6f]", p.lon, p.lat)
}
