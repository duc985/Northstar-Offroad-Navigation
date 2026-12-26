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
        distanceMeters(GeoPoint(lat, lon), GeoPoint(station.lat, station.lon)) < SAME_PLACE_M
