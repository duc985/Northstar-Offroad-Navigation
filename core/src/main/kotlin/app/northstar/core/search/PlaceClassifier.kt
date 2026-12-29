package app.northstar.core.search

import app.northstar.core.units

/**
 * Category buttons of the search: the nearest of these first. [kind] is the kind [PlaceClassifier] gives them, unless
 * [special] names a more exact one for a tag. [first]: kinds listed before the others, even when further away.
 * [reachM]: how far the search goes when none of [first] is nearby.
 */
enum class SearchCategory(
    val label: String, val kind: String, private val tags: Map<String, Set<String>>,
    private val special: Map<String, String> = emptyMap(), val first: Set<String> = emptySet(), val reachM: Double = 10_000.0,
) {
    FUEL("Fuel station", "fuel", mapOf("amenity" to setOf("fuel"))),
    CAFE("Café", "cafe", mapOf("amenity" to setOf("cafe"))),
    HOTEL("Hotel", "hotel", mapOf("tourism" to setOf("hotel", "motel", "guest_house", "hostel"))),
    RESTAURANT("Restaurant", "restaurant", mapOf("amenity" to setOf("restaurant", "fast_food")), mapOf("fast_food" to "fast food")),
    /** OpenAndroMaps only has the dealers (shop=motorcycle, shop=car), no repair shops without sales; other maps may. */
    WORKSHOP(
        "Workshop", "workshop", mapOf("shop" to setOf("motorcycle", "motorcycle_repair", "car", "car_repair"), "craft" to setOf("mechanic")),
        mapOf("motorcycle" to "motorcycle dealer", "motorcycle_repair" to "motorcycle workshop", "car" to "car dealer", "car_repair" to "car workshop"),
        first = setOf("motorcycle dealer", "motorcycle workshop"), reachM = 30_000.0,
    );

    /** Every kind a place of this category can have. */
    val kinds: Set<String> = special.values.toSet() + kind

    fun matches(tags: Map<String, String>) = kindOf(tags) != null

    /** What the element is, null when it doesn't belong here. */
    fun kindOf(tags: Map<String, String>): String? =
        this.tags.firstNotNullOfOrNull { (k, values) -> tags[k]?.takeIf { it in values } }?.let { special[it] ?: kind }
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
            category != null -> category.kindOf(tags)!! to 5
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

/** Distance as shown in the search and on the destination card: "350 m", "2.4 km", "17 km" (or ft and miles). */
fun distanceLabel(m: Double): String = units.shortDistance(m)
