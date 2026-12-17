package app.northstar.core.search

import kotlin.math.roundToInt

/** Category buttons of the search: the nearest of these first. [kind] is the kind [PlaceClassifier] gives them. */
enum class SearchCategory(val label: String, val kind: String, private val tags: Map<String, Set<String>>) {
    FUEL("Fuel station", "fuel", mapOf("amenity" to setOf("fuel"))),
    CAFE("Café", "cafe", mapOf("amenity" to setOf("cafe"))),
    HOTEL("Hotel", "hotel", mapOf("tourism" to setOf("hotel", "motel", "guest_house", "hostel")));

    fun matches(tags: Map<String, String>) = this.tags.any { (k, values) -> tags[k] in values }
}

/** Turns the OSM tags of a map element into a searchable [NamedPlace]: its name, what it is, how important. */
object PlaceClassifier {
    private val PLACE_WEIGHT = mapOf("city" to 0, "town" to 1, "village" to 2, "suburb" to 2, "hamlet" to 3, "locality" to 3)

    /** null for elements without a usable name (unnamed POIs of a [SearchCategory] get its label). */
    fun fromTags(tags: Map<String, String>, lat: Double, lon: Double): NamedPlace? {
        val category = SearchCategory.entries.firstOrNull { it.matches(tags) }
        val name = tags["name"]
            ?: tags["addr:housenumber"]?.let { n -> tags["addr:street"]?.let { "$it $n" } }
            ?: category?.let { tags["brand"] ?: tags["operator"] ?: it.label }
            ?: return null
        if (name.isBlank() || name.length > 120) return null
        val (kind, weight) = when {
            category != null -> category.kind to 5
            tags["place"] != null -> tags.getValue("place").let { it to (PLACE_WEIGHT[it] ?: 3) }
            tags["highway"] != null -> "street" to 4
            tags["amenity"] != null -> tags.getValue("amenity") to 5
            tags["shop"] != null -> "shop" to 5
            tags["tourism"] != null -> tags.getValue("tourism") to 5
            tags["natural"] != null -> tags.getValue("natural") to 6
            else -> (tags.keys.firstOrNull { it != "name" && it != "ele" } ?: "place") to 6
        }
        return NamedPlace(name, kind.replace('_', ' '), lat, lon, weight)
    }
}

/** Distance as shown in the search and on the destination card: "350 m", "2.4 km", "17 km". */
fun distanceLabel(m: Double): String = when {
    m < 1000 -> "${(m / 10).roundToInt() * 10} m"
    m < 10_000 -> "%.1f km".format(java.util.Locale.ROOT, m / 1000)
    else -> "${(m / 1000).roundToInt()} km"
}
