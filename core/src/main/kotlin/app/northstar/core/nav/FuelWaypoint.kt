package app.northstar.core.nav

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.PoiKind
import app.northstar.core.gpx.PoiSymbols
import app.northstar.core.gpx.Waypoint

private const val SAME_PLACE_M = 150.0
private val FUEL_NAME = Regex("\\b(gas|fuel|petrol|benzin|tankstelle|gasolinera|gasolina)\\b", RegexOption.IGNORE_CASE)

/**
 * A fuel waypoint of the GPX file at [station] of the map: both mean the same place, showing them twice only takes room.
 * By symbol or name: a hotel or a viewpoint beside the station is a place of its own.
 */
fun Waypoint.isStation(station: FuelStation): Boolean =
    (PoiSymbols.kind(sym) == PoiKind.FUEL || name?.let(FUEL_NAME::containsMatchIn) == true) &&
        station.isAt(lat, lon)

/** The place the rider is on the way to is this station: its name and distance are on the screen already. */
fun FuelStation.isAt(lat: Double, lon: Double): Boolean = distanceMeters(GeoPoint(this.lat, this.lon), GeoPoint(lat, lon)) < SAME_PLACE_M

/**
 * On a route to the fuel station [goal] that one is the next: the first one along the way may be kilometers off it, and the
 * rider has already chosen. Everything about fuel (rows, range, warning) then means the station the rider is heading for.
 */
fun NavState.toStation(goal: FuelStation): NavState =
    match?.let { copy(nextFuel = Ahead(goal, it.remainingM, 0.0), fuelKnown = true) } ?: this
