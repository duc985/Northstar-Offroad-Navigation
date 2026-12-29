package app.northstar.routing

import app.northstar.core.search.NamedPlace

/** Where a route leads: a place, or – with [then] – the point where a track is joined (its start, or the nearest one from here). */
data class RouteGoal(val destination: NamedPlace, val then: RouteNavigator.TrackRef? = null) {
    /** The same for the rider: a place by its position (its name can be edited), the nearest point of a track moves with the rider. */
    fun isSame(other: RouteGoal): Boolean = (if (then == null) other.then == null else then.isSame(other.then)) &&
        if (then != null) destination.kind == other.destination.kind
        else destination.lat == other.destination.lat && destination.lon == other.destination.lon
}

/** Routing files ([names]) that the route to [goal] needs and the device doesn't have. */
data class MissingFiles(val names: List<String>, val goal: RouteGoal)
