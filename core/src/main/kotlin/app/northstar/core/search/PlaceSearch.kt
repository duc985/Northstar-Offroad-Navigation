package app.northstar.core.search

import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import java.text.Normalizer

/** A named thing from the offline map: a town, a street, a POI. [weight]: lower = more important (towns first). */
data class NamedPlace(val name: String, val kind: String, val lat: Double, val lon: Double, val weight: Int = 5)

/** A search result with its distance from where the rider looks. */
data class PlaceHit(val place: NamedPlace, val distanceM: Double)

/**
 * Offline search over names read from the map (no address server): matches ignore case and accents,
 * whole-name and prefix matches come first, then important places, then the nearest.
 */
object PlaceSearch {

    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

    /** 0 = same name, 1 = name starts with it, 2 = a word starts with it, 3 = somewhere inside; null = no match. */
    fun matchQuality(name: String, query: String): Int? {
        val n = normalize(name); val q = normalize(query)
        if (q.isEmpty()) return null
        return when {
            n == q -> 0
            n.startsWith(q) -> 1
            n.split(' ', '-', '/', '(', '\'').any { it.startsWith(q) } -> 2
            n.contains(q) -> 3
            else -> null
        }
    }

    /** The nearest [limit] places whose kind is one of [kinds]; one per spot (a station as point and area). [first]: these kinds before the others. */
    fun nearest(items: List<NamedPlace>, kinds: Set<String>, lat: Double, lon: Double, limit: Int = 30, first: Set<String> = emptySet()): List<PlaceHit> {
        val here = GeoPoint(lat, lon)
        val out = ArrayList<PlaceHit>()
        for (h in items.filter { it.kind in kinds }.map { PlaceHit(it, distanceMeters(here, GeoPoint(it.lat, it.lon))) }
            .sortedWith(compareBy({ it.place.kind !in first }, { it.distanceM }))) {
            if (out.none { distanceMeters(GeoPoint(it.place.lat, it.place.lon), GeoPoint(h.place.lat, h.place.lon)) < 60 }) out += h
            if (out.size >= limit) break
        }
        return out
    }

    /**
     * The best [limit] matches of [query] around [lat]/[lon]. The same name close by (a street split into
     * many ways, a station mapped as point and area) counts once.
     */
    fun search(items: List<NamedPlace>, query: String, lat: Double, lon: Double, limit: Int = 30): List<PlaceHit> {
        if (normalize(query).length < 2) return emptyList()
        val here = GeoPoint(lat, lon)
        val ranked = items.mapNotNull { p ->
            matchQuality(p.name, query)?.let { q -> Triple(p, q, distanceMeters(here, GeoPoint(p.lat, p.lon))) }
        }.sortedWith(compareBy({ minOf(it.second, 2) }, { it.first.weight }, { it.third }))
        val out = ArrayList<PlaceHit>()
        for ((p, _, d) in ranked) {
            val dup = out.any { h ->
                normalize(h.place.name) == normalize(p.name) && h.place.kind == p.kind &&
                    distanceMeters(GeoPoint(h.place.lat, h.place.lon), GeoPoint(p.lat, p.lon)) < 1500
            }
            if (!dup) out += PlaceHit(p, d)
            if (out.size >= limit) break
        }
        return out
    }
}
