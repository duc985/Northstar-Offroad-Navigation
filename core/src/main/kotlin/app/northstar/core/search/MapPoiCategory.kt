package app.northstar.core.search

/** Every value of a key. */
private const val ANY = "*"

/**
 * Groups of the map's own POIs (OSM tags as in the OpenAndroMaps files) the rider can show or hide. [onByDefault]: what
 * a motorcycle trip needs. Landscape (peaks, springs, barriers, place names, churches) belongs to no group and always stays.
 */
enum class MapPoiCategory(val label: String, val detail: String, val onByDefault: Boolean, private val tags: Map<String, Set<String>>) {
    FUEL("Fuel", "Gas and charging stations", true, mapOf("amenity" to setOf("fuel", "charging_station"))),
    WORKSHOP("Workshop", "Motorcycle and car dealers", true, mapOf(
        "shop" to setOf("motorcycle", "motorcycle_repair", "car", "car_repair", "car_parts", "tyres"),
        "craft" to setOf("mechanic"),
    )),
    LODGING("Lodging", "Hotels, huts, camp sites", true, mapOf(
        "tourism" to setOf("hotel", "motel", "guest_house", "hostel", "chalet", "apartment", "alpine_hut", "wilderness_hut", "camp_site", "caravan_site", "camp_pitch"),
        "building" to setOf("hotel"),
    )),
    FOOD("Food", "Restaurants, cafés, bars", true, mapOf(
        "amenity" to setOf("restaurant", "cafe", "fast_food", "biergarten", "pub", "bar", "food_court", "ice_cream"),
    )),
    WATER("Water", "Drinking water, wells", true, mapOf(
        "amenity" to setOf("drinking_water", "water_point"), "waterway" to setOf("water_point"), "man_made" to setOf("water_well"),
    )),
    VIEWPOINT("Viewpoint", "Scenic spots", true, mapOf("tourism" to setOf("viewpoint"))),
    PARKING("Parking", "Car parks", false, mapOf(
        "amenity" to setOf("parking", "parking_space", "parking_entrance", "motorcycle_parking", "bicycle_parking"),
    )),
    SHOPS("Shops", "Supermarkets, bakeries …", false, mapOf("shop" to setOf(ANY), "amenity" to setOf("marketplace"))),
    EMERGENCY("Emergency", "Hospitals, police, pharmacies", false, mapOf(
        "amenity" to setOf(
            "hospital", "clinic", "doctors", "dentist", "pharmacy", "police", "fire_station", "emergency_phone", "telephone",
            "ranger_station", "mountain_rescue",
        ),
        "emergency" to setOf(ANY), "healthcare" to setOf(ANY),
    )),
    REST("Rest areas", "Shelters, benches, toilets, picnic", false, mapOf(
        "amenity" to setOf("shelter", "bench", "lounger", "bbq", "toilets", "shower", "waste_basket"), "shelter_type" to setOf(ANY),
        "tourism" to setOf("picnic_site"), "leisure" to setOf("picnic_table", "firepit"),
    )),
    SIGHTS("Sights", "Castles, museums, monuments", false, mapOf(
        "tourism" to setOf("attraction", "artwork", "museum", "gallery", "theme_park", "zoo"), "historic" to setOf(ANY),
        "amenity" to setOf("theatre", "cinema", "library"), "building" to setOf("museum", "castle", "library"),
        "memorial" to setOf(ANY), "attraction" to setOf(ANY),
    )),
    SERVICES("Services", "Banks, post, info boards …", false, mapOf(
        "amenity" to setOf(
            "bank", "atm", "post_office", "post_box", "recycling", "waste_disposal", "vending_machine", "car_wash", "public_bookcase",
            "bicycle_rental", "bicycle_repair_station", "ebike_charging_commercial", "ebike_charging_customer", "ebike_charging_public",
            "ebike_charging_station",
        ),
        "tourism" to setOf("information"), "information" to setOf(ANY), "vending" to setOf(ANY), "leisure" to setOf("playground"),
    ));

    companion object {
        val DEFAULT: Set<MapPoiCategory> = entries.filterTo(mutableSetOf()) { it.onByDefault }

        /** The category a tag puts an element into, null for everything that isn't such a POI. */
        fun of(key: String, value: String): MapPoiCategory? {
            if (value == "no") return null
            return entries.firstOrNull { it.tags[key]?.contains(value) == true } ?: entries.firstOrNull { it.tags[key]?.contains(ANY) == true }
        }

        /** Saved names → categories; unknown ones (another app version) are ignored. */
        fun fromNames(names: Collection<String>): Set<MapPoiCategory> = entries.filterTo(mutableSetOf()) { it.name in names }
    }
}
