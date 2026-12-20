package app.northstar.core.route

import app.northstar.core.GeoPoint
import java.util.Locale

/**
 * Road types the rider wants to keep off ("Avoid motorways", "Avoid toll roads"). Avoided means strongly penalised,
 * not forbidden: when there is no other way (a motorway-only bridge, a toll tunnel) the router still uses it, rather
 * than finding no route at all.
 */
data class RouteAvoid(val motorways: Boolean = false, val tolls: Boolean = false) {
    val any: Boolean get() = motorways || tolls

    /** Short text for the rider ("no motorways · no tolls"); empty when nothing is avoided. */
    val label: String
        get() = listOfNotNull("no motorways".takeIf { motorways }, "no tolls".takeIf { tolls }).joinToString(" · ")

    companion object {
        val NONE = RouteAvoid()
    }
}

/** Northstar's own BRouter profiles (assets/brouter) with the rider's [RouteAvoid] switched in. */
object BRouterProfiles {
    const val MOTORWAYS_OFF = "assign avoid_motorways = false"
    const val TOLLS_OFF = "assign avoid_toll = false"

    /**
     * [profile] text with the avoid switches set. The profiles declare both switches as `false` in their global
     * context; a profile without them is a broken asset, so this fails loudly instead of ignoring the rider's choice.
     */
    fun apply(profile: String, avoid: RouteAvoid): String {
        require(MOTORWAYS_OFF in profile && TOLLS_OFF in profile) { "BRouter profile lacks the avoid switches" }
        var text = profile
        if (avoid.motorways) text = text.replace(MOTORWAYS_OFF, "assign avoid_motorways = true")
        if (avoid.tolls) text = text.replace(TOLLS_OFF, "assign avoid_toll = true")
        return text
    }
}

/** Requests to the GraphHopper Directions API. */
object GraphHopperRequest {
    /** Priority factor for avoided roads: GraphHopper advises 0.01 instead of 0 so a route is still found. */
    private const val AVOID_PRIORITY = "0.01"

    /**
     * JSON body for `POST /route` with a custom model that keeps off what [avoid] names (flexible mode,
     * `ch.disable`). Answer format as the GET request: `points_encoded=false`, instructions on.
     */
    fun routeBody(from: GeoPoint, to: GeoPoint, profile: RouteProfile, avoid: RouteAvoid): String {
        val rules = buildList {
            if (avoid.motorways) add("road_class == MOTORWAY")
            if (avoid.tolls) add("toll == ALL")
        }.joinToString(",") { """{"if":"$it","multiply_by":"$AVOID_PRIORITY"}""" }
        return buildString {
            append("""{"points":[""").append(lonLat(from)).append(',').append(lonLat(to)).append("],")
            append(""""profile":"""").append(GraphHopperFormat.profile(profile)).append("\",")
            append(""""locale":"en","instructions":true,"calc_points":true,"points_encoded":false,"elevation":false,""")
            append(""""ch.disable":true,"custom_model":{"priority":[""").append(rules).append("]}}")
        }
    }

    private fun lonLat(p: GeoPoint) = String.format(Locale.US, "[%.6f,%.6f]", p.lon, p.lat)
}
