package app.northstar.core.search

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import kotlin.math.cos
import kotlin.math.hypot

/** An element of the map around a spot: its OSM tags and its line or outline (one point for a POI). */
class SpotElement(val tags: Map<String, String>, val lats: DoubleArray, val lons: DoubleArray)

/** What the offline map knows about a spot – the "address" in the ⓘ of a waypoint. */
class SpotInfo(
    /** Nearest named road, with the house number if the map has one right there. */
    val street: String?,
    val streetM: Double,
    /** Nearest village, town or city. */
    val place: PlaceHit?,
    /** The next bigger town when [place] is only a village or part of a town. */
    val town: PlaceHit?,
    /** What stands right there (fuel station, café, viewpoint …), nearest first. */
    val here: List<PlaceHit>,
) {
    val isEmpty: Boolean get() = street == null && place == null && here.isEmpty()
}

/** Describes a spot from map elements around it, without any address server. Pure logic; reading the map is in the app. */
object SpotLookup {
    /** Roads further away than this say nothing about the spot. */
    const val STREET_M = 2_000.0
    const val HERE_M = 60.0
    private const val HOUSE_M = 40.0
    /** A symbol lies exactly on its place; the rest is rounding. */
    private const val SYMBOL_M = 3.0
    private const val VILLAGE_M = 15_000.0
    private const val TOWN_M = 40_000.0
    private const val MAX_HERE = 3

    private val TOWNS = setOf("city", "town")
    private val SETTLEMENTS = TOWNS + setOf("village", "suburb", "hamlet")

    /** [near]: everything close by (roads, POIs, areas); [places]: towns and villages of the region. */
    fun describe(lat: Double, lon: Double, near: List<SpotElement>, places: List<SpotElement>): SpotInfo {
        var street: String? = null
        var streetM = STREET_M
        var house: Pair<String?, String>? = null // street (if tagged) and number
        var houseM = HOUSE_M
        val here = ArrayList<PlaceHit>()
        for (e in near) {
            if (e.lats.isEmpty()) continue
            val name = e.tags["name"]?.takeIf(::usable)
            if (e.tags["highway"] != null && e.lats.size > 1) {
                val road = name ?: e.tags["ref"]?.takeIf(::usable) ?: continue
                val d = distanceTo(lat, lon, e)
                if (d < streetM) { street = road; streetM = d }
                continue
            }
            val d = distanceTo(lat, lon, e)
            e.tags["addr:housenumber"]?.takeIf(::usable)?.let { n -> if (d < houseM) { houseM = d; house = e.tags["addr:street"]?.takeIf(::usable) to n } }
            if (d <= HERE_M) thing(e, name)?.let { here += PlaceHit(it, d) }
        }
        house?.let { (onStreet, number) -> (onStreet ?: street)?.let { street = "$it $number"; streetM = houseM } }

        val from = GeoPoint(lat, lon)
        val settlements = places.mapNotNull { e ->
            val kind = e.tags["place"]?.takeIf { it in SETTLEMENTS } ?: return@mapNotNull null
            val name = e.tags["name"]?.takeIf(::usable) ?: return@mapNotNull null
            if (e.lats.isEmpty()) return@mapNotNull null
            PlaceHit(NamedPlace(name, kind, e.lats[0], e.lons[0]), distanceMeters(from, GeoPoint(e.lats[0], e.lons[0])))
        }.sortedBy { it.distanceM }
        val place = settlements.firstOrNull { it.distanceM <= if (it.place.kind in TOWNS) TOWN_M else VILLAGE_M }
        val town = if (place == null || place.place.kind in TOWNS) null
            else settlements.firstOrNull { it.place.kind in TOWNS && it.distanceM <= TOWN_M && it.place.name != place.place.name }
        return SpotInfo(
            street, if (street == null) 0.0 else streetM, place, town,
            here.sortedBy { it.distanceM }.distinctBy { PlaceSearch.normalize(it.place.name) }.take(MAX_HERE),
        )
    }

    /**
     * What a symbol of the map at this point stands for: a point there, else the area around it (a symbol sits in its middle),
     * else a point with a name that is no such POI (a peak); null = nothing worth telling (a gate, a lone tree).
     */
    fun placeAt(lat: Double, lon: Double, near: List<SpotElement>): NamedPlace? {
        val points = near.filter { it.lats.size == 1 && distanceTo(lat, lon, it) <= SYMBOL_M }.sortedBy { distanceTo(lat, lon, it) }
        val areas = near.filter { it.lats.size > 1 && it.tags["highway"] == null && distanceTo(lat, lon, it) <= SYMBOL_M }.sortedBy(::extent)
        val found = (points + areas).firstNotNullOfOrNull { e -> thing(e, e.tags["name"]?.takeIf(::usable)) }
            ?: points.firstNotNullOfOrNull { e -> PlaceClassifier.fromTags(e.tags, lat, lon) }
        return found?.copy(lat = lat, lon = lon)
    }

    /** Size of an area (degrees, only to compare): inside a zoo, the café's outline is meant, not the zoo's. */
    private fun extent(e: SpotElement) = (e.lats.max() - e.lats.min()) + (e.lons.max() - e.lons.min())

    /** What an element is, by a name or (unnamed: a viewpoint, a shelter) by its kind; null = nothing worth telling. */
    private fun thing(e: SpotElement, name: String?): NamedPlace? {
        val tag = e.tags.entries.firstOrNull { (k, v) -> MapPoiCategory.of(k, v) != null } ?: return null
        // "shelter_type=…", "emergency=yes": the category says more than the value
        val value = tag.value.takeIf { it != "yes" && it.length in 3..40 } ?: MapPoiCategory.of(tag.key, tag.value)!!.label
        val kind = value.replace('_', ' ').lowercase()
        val label = name ?: (e.tags["brand"] ?: e.tags["operator"])?.takeIf(::usable) ?: kind.replaceFirstChar { it.uppercase() }
        return NamedPlace(label, kind, e.lats[0], e.lons[0])
    }

    private fun usable(s: String) = s.isNotBlank() && s.length <= 120

    /** Metres from the spot to the element's point, line or outline; 0 inside a closed outline. */
    internal fun distanceTo(lat: Double, lon: Double, e: SpotElement): Double {
        val my = 111_195.0
        val mx = my * cos(Math.toRadians(lat))
        fun x(i: Int) = (e.lons[i] - lon) * mx
        fun y(i: Int) = (e.lats[i] - lat) * my
        if (e.lats.size == 1) return hypot(x(0), y(0))
        var best = Double.MAX_VALUE
        var inside = false
        for (i in 1 until e.lats.size) {
            val ax = x(i - 1); val ay = y(i - 1); val bx = x(i); val by = y(i)
            val dx = bx - ax; val dy = by - ay
            val len = dx * dx + dy * dy
            val t = if (len == 0.0) 0.0 else (-(ax * dx + ay * dy) / len).coerceIn(0.0, 1.0)
            best = minOf(best, hypot(ax + t * dx, ay + t * dy))
            // Ray to the east: crossings of the outline
            if ((ay > 0) != (by > 0) && ax + (-ay) / (by - ay) * dx > 0) inside = !inside
        }
        val last = e.lats.lastIndex
        val closed = last >= 3 && e.lats[0] == e.lats[last] && e.lons[0] == e.lons[last]
        return if (closed && inside && e.tags["highway"] == null) 0.0 else best
    }
}
