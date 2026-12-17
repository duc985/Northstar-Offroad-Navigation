package app.northstar.core.gpx

/** What a POI is, for its map symbol – from the GPX symbol name (Garmin's standard names and common variants). */
enum class PoiKind { FUEL, CAMPING, FOOD, LODGING, PARKING, SCENIC, WATER, SHOP, REPAIR, MEDICAL, DANGER, INFO, FLAG, CHURCH, DEFAULT }

object PoiSymbols {
    /** Words of the symbol name → kind; checked in this order (first match wins). */
    private val rules: List<Pair<List<String>, PoiKind>> = listOf(
        listOf("gas station", "fuel", "petrol") to PoiKind.FUEL,
        listOf("campground", "camping", "rv park", "tent") to PoiKind.CAMPING,
        listOf("restaurant", "fast food", "pizza", "bar", "food", "cafe", "coffee") to PoiKind.FOOD,
        listOf("lodging", "hotel", "motel", "residence", "hostel") to PoiKind.LODGING,
        listOf("parking") to PoiKind.PARKING,
        listOf("scenic", "summit", "overlook", "viewpoint", "photo", "mountain") to PoiKind.SCENIC,
        listOf("drinking water", "water source", "water") to PoiKind.WATER,
        listOf("shopping", "convenience", "store", "shop", "supermarket") to PoiKind.SHOP,
        listOf("car repair", "repair", "mechanic", "tire", "wrench") to PoiKind.REPAIR,
        listOf("hospital", "medical", "first aid", "pharmacy") to PoiKind.MEDICAL,
        listOf("danger", "skull", "hazard", "warning") to PoiKind.DANGER,
        listOf("information", "info") to PoiKind.INFO,
        listOf("flag", "pin", "navaid") to PoiKind.FLAG,
        listOf("church", "chapel") to PoiKind.CHURCH,
    )

    fun kind(sym: String?): PoiKind {
        val s = sym?.lowercase()?.trim().orEmpty()
        if (s.isEmpty()) return PoiKind.DEFAULT
        return rules.firstOrNull { (words, _) -> words.any { s.contains(it) } }?.second ?: PoiKind.DEFAULT
    }

    /** The symbol name to write for [kind] (Garmin's standard names, read back as the same kind); null = plain POI. */
    fun symOf(kind: PoiKind): String? = when (kind) {
        PoiKind.FUEL -> "Gas Station"
        PoiKind.CAMPING -> "Campground"
        PoiKind.FOOD -> "Restaurant"
        PoiKind.LODGING -> "Lodging"
        PoiKind.PARKING -> "Parking Area"
        PoiKind.SCENIC -> "Scenic Area"
        PoiKind.WATER -> "Drinking Water"
        PoiKind.SHOP -> "Shopping Center"
        PoiKind.REPAIR -> "Car Repair"
        PoiKind.MEDICAL -> "Medical Facility"
        PoiKind.DANGER -> "Danger Area"
        PoiKind.INFO -> "Information"
        PoiKind.FLAG -> "Flag"
        PoiKind.CHURCH -> "Church"
        PoiKind.DEFAULT -> null
    }

    /** Color named in a Garmin symbol ("Flag, Blue", "Pin, Red", "Navaid, Green") as ARGB, else null. */
    fun namedColor(sym: String?): Int? {
        val s = sym?.lowercase() ?: return null
        val name = s.substringAfter(',', "").trim().ifEmpty { return null }
        return NAMED_COLORS[name]
    }

    private val NAMED_COLORS = mapOf(
        "red" to 0xFFD32F2F.toInt(), "blue" to 0xFF1976D2.toInt(), "green" to 0xFF388E3C.toInt(),
        "yellow" to 0xFFFBC02D.toInt(), "orange" to 0xFFF57C00.toInt(), "violet" to 0xFF7B1FA2.toInt(),
        "purple" to 0xFF7B1FA2.toInt(), "black" to 0xFF212121.toInt(), "white" to 0xFFFAFAFA.toInt(),
        "amber" to 0xFFFFA000.toInt(),
    )
}
