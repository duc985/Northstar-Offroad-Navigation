package app.northstar.module

import app.northstar.core.GeoPoint
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.search.NamedPlace

/**
 * Computes routes for "Navigate" on the destination card ([NorthstarModule.routeProvider]). The rider picks the router
 * there by its [label]; Northstar follows the result like a track and shows its turn instructions.
 */
interface RouteProvider {
    /** Button text, short: "Offline", "Online". */
    val label: String

    /** True if it needs the internet (Northstar says so when there is none). */
    val online: Boolean

    /**
     * A route from [from] to [to]. Blocking – Northstar calls it off the main thread. [headingDeg]: the rider's course,
     * if known (a router may start in that direction). Throws [app.northstar.core.route.RoutingException] with a message
     * for the rider when there is no route. [avoid]: road types the rider wants to keep off (motorways, toll roads) –
     * a router should use them only when there is no other way.
     */
    fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route

    /**
     * The same with other ways to choose from ("Other route"): the best one first, as [route] gives it, then others as far as
     * the router knows any. They may still be much the same. Each is only computed when it is asked for; to be read once.
     */
    fun routes(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Sequence<Route> =
        sequence { yield(route(from, to, profile, headingDeg, avoid)) }

    /** The rider doesn't want the running [route] any more: end it soon. Main thread, must not block. */
    fun cancel() {}
}

/** Finds addresses and places for the search dialog ([NorthstarModule.placeSearch]); the rider picks it by its [label]. */
interface PlaceSearchProvider {
    val label: String

    /** Places matching [query], best first, preferring those near [near]. Blocking – called off the main thread. */
    fun search(query: String, near: GeoPoint, limit: Int): List<NamedPlace>
}
