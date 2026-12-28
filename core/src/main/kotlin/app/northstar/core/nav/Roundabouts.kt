package app.northstar.core.nav

import app.northstar.core.angleDiff
import app.northstar.core.gpx.Track
import app.northstar.core.normalizeDegrees
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin

/** A road at a roundabout. [bearingDeg]: where it lies as seen from the middle; [enter]/[leave]: which way it may be ridden. */
class RoundaboutArm(val bearingDeg: Double, val enter: Boolean, val leave: Boolean, val road: String, /** An exit riders count. */ val counts: Boolean = true)

/**
 * A roundabout of the map. The offline maps don't say "junction=roundabout"; it is recognised by its shape: a small round
 * circuit of one-way roads. [arms] in riding order around the ring.
 */
class Roundabout internal constructor(
    val lat: Double, val lon: Double, val radiusM: Double,
    /** Seen from above; true where traffic keeps left. */
    val clockwise: Boolean,
    internal val roads: List<Road>,
    /** A road leads across the middle (Spain, "glorieta partida"): who takes it doesn't ride around. */
    val split: Boolean = false,
) {
    /** A road touching the ring at [order] (riding order); x/y where it is [REACH_M] outside the ring, metres from the middle. */
    internal class Road(val order: Int, val enter: Boolean, val leave: Boolean, val x: Double, val y: Double, val kind: String) {
        /** The other carriageway of the same road. */
        fun sameAs(o: Road) = hypot(x - o.x, y - o.y) < RoundaboutFinder.SAME_ROAD_M
        /** Tracks and closed roads are no exits a rider counts. */
        val counts: Boolean get() = !kind.startsWith("track") && !kind.endsWith("/acc_no") && !kind.endsWith("/private")
    }

    val arms: List<RoundaboutArm> get() = roads.map { RoundaboutArm(normalizeDegrees(Math.toDegrees(atan2(it.x, it.y))), it.enter, it.leave, it.kind, it.counts) }
}

/**
 * A roundabout on the way, seen in travel direction. [exit]: the exit to take (1 = first), null if the map and the track don't
 * agree clearly enough – then no number is better than a wrong one. [enterDeg]/[leaveDeg]: bearings from the middle.
 */
class RoundaboutPass(
    val roundabout: Roundabout, val startM: Double, val endM: Double, val exit: Int?, val enterDeg: Double, val leaveDeg: Double,
)

/** The next roundabout: [distanceM] to it, 0 while riding around. [announced]: near enough to be shown ([RoundaboutNotice]). */
class RoundaboutAhead(val pass: RoundaboutPass, val distanceM: Double, val announced: Boolean = false) {
    /** Comes before [curve]: a turn on the way to the roundabout is never hidden by it, however near both are. */
    fun isFirst(curve: CurveAhead?): Boolean = announced && (curve == null || curve.curve.startM > pass.startM)
}

/** When a roundabout is shown: from 200 m before it on, from 300 m above 70 km/h. Once shown it stays, also when braking. */
class RoundaboutNotice {
    private var shown: RoundaboutPass? = null

    fun update(next: RoundaboutAhead?, speedMps: Double): RoundaboutAhead? {
        val near = next != null && next.distanceM <= if (speedMps > FAST_MPS) FAR_M else NEAR_M
        // Beyond both limits again (the ride jumped back): from the start
        shown = next?.pass?.takeIf { near || it === shown && next.distanceM <= FAR_M }
        return next?.let { RoundaboutAhead(it.pass, it.distanceM, announced = shown != null) }
    }

    private companion object { const val NEAR_M = 200.0; const val FAR_M = 300.0; const val FAST_MPS = 70 / 3.6 }
}

/** Finds roundabouts in the ways of the offline map. */
object RoundaboutFinder {
    const val REACH_M = 20.0
    /** Roads nearer to each other than this, [REACH_M] outside the ring, are one. */
    internal const val SAME_ROAD_M = 9.0
    private const val MAX_PERIMETER_M = 600.0
    private const val MIN_PERIMETER_M = 18.0
    /** Sharper corners belong to blocks of one-way streets. */
    private const val MAX_CORNER_DEG = 75.0
    private const val CUT_M = 0.4

    private val ROADS = setOf(
        "motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link",
        "unclassified", "residential", "living_street", "road", "service", "track",
    )

    /** The same point can differ by a micro-degree (0.1 m) from one map tile to the next: the first one stands for all. */
    private class Points {
        private val first = HashMap<Long, Long>()
        fun at(lat: Double, lon: Double): Long {
            val k = key(lat, lon)
            first[k]?.let { return it }
            for (i in -1..1) for (j in -1..1) first[key(lat + i * 1e-6, lon + j * 1e-6)]?.let { first[k] = it; return it }
            first[k] = k
            return k
        }
    }

    private class Edge(val to: Long, val forward: Boolean, val backward: Boolean, val kind: String) {
        val isRoad get() = !kind.startsWith("track") && !kind.startsWith("service")
    }

    fun find(ways: List<MapWay>): List<Roundabout> {
        val edges = HashMap<Long, MutableList<Edge>>()
        fun add(a: Long, b: Long, forward: Boolean, backward: Boolean, kind: String) {
            val l = edges.getOrPut(a) { ArrayList(3) }
            // The same way comes with every map tile it touches
            if (l.none { it.to == b && it.forward == forward && it.backward == backward }) l += Edge(b, forward, backward, kind)
        }
        val points = Points()
        for (w in ways) {
            if (w.tags["highway"] !in ROADS) continue
            val oneway = w.tags["oneway"]
            val kind = w.tags["highway"] + (w.tags["access"]?.let { "/$it" } ?: "")
            val f = oneway != "-1"; val r = oneway != "yes"
            for (i in 1 until w.lats.size) {
                val a = points.at(w.lats[i - 1], w.lons[i - 1]); val b = points.at(w.lats[i], w.lons[i])
                if (a == b) continue
                add(a, b, f, r, kind); add(b, a, r, f, kind)
            }
        }
        dropCutEnds(edges)
        val found = ArrayList<Roundabout>()
        val used = HashSet<Pair<Long, Long>>()
        for ((a, list) in edges) for (e in list) {
            if (!e.forward || e.backward || (a to e.to) in used) continue
            for (clockwise in listOf(false, true)) {
                val ring = walk(edges, a, e.to, clockwise) ?: continue
                for (i in ring.indices) used += ring[i] to ring[(i + 1) % ring.size]
                describe(edges, ring, clockwise)?.let(found::add)
                break
            }
        }
        return found
    }

    /**
     * The map cuts ways at the edge of a tile, somewhere between two of their points, and the next tile has them again in
     * full: the cut piece ends on the full one and would be a road of its own.
     */
    private fun dropCutEnds(edges: Map<Long, MutableList<Edge>>) {
        for ((from, list) in edges) if (list.size > 1) list.removeAll(list.filter { cut ->
            edges[cut.to]?.size == 1 && list.any {
                it !== cut && it.to != cut.to && it.forward == cut.forward && it.backward == cut.backward && dist(from, it.to) > dist(from, cut.to) &&
                    abs(angleDiff(heading(from, it.to), heading(from, cut.to))) < 90 &&
                    dist(from, cut.to) * abs(sin(Math.toRadians(angleDiff(heading(from, it.to), heading(from, cut.to))))) < CUT_M
            }
        }.toSet())
    }

    /** Follows the one-way roads from [a] over [b], always as far to the inside as possible, until back at [a]; null if that is no ring. */
    private fun walk(edges: Map<Long, List<Edge>>, a: Long, b: Long, clockwise: Boolean): List<Long>? {
        val side = if (clockwise) 1 else -1 // sign of the turns: right = positive
        val ring = arrayListOf(a)
        var from = a; var at = b
        var length = dist(a, b); var turned = 0.0
        while (length <= MAX_PERIMETER_M && ring.size < 200) {
            val h = heading(from, at)
            if (at == a) {
                val last = angleDiff(h, heading(a, b))
                turned += last
                if (last * side < -20 || abs(last) > MAX_CORNER_DEG || abs(turned * side - 360) > 5 || length < MIN_PERIMETER_M) return null
                return ring.takeIf { isRound(it, length) }
            }
            if (at in ring) return null
            ring += at
            val next = edges[at].orEmpty().filter { it.forward && !it.backward && it.to != from }
                .map { it to angleDiff(h, heading(at, it.to)) * side }.filter { it.second in -20.0..MAX_CORNER_DEG }.maxByOrNull { it.second } ?: return null
            turned += next.second * side
            from = at; at = next.first.to
            length += dist(from, at)
        }
        return null
    }

    /** Area compared with a circle of the same length: a drawn-out loop of two carriageways is far from it. */
    private fun isRound(ring: List<Long>, length: Double): Boolean {
        val o = ring[0]
        var area = 0.0
        for (i in ring.indices) {
            val (x1, y1) = xy(o, ring[i]); val (x2, y2) = xy(o, ring[(i + 1) % ring.size])
            area += x1 * y2 - x2 * y1
        }
        return 4 * PI * abs(area / 2) / (length * length) > 0.6
    }

    private fun describe(edges: Map<Long, List<Edge>>, ring: List<Long>, clockwise: Boolean): Roundabout? {
        // Middle weighted by length: the points are not evenly spread
        var sx = 0.0; var sy = 0.0; var len = 0.0
        for (i in ring.indices) {
            val (x1, y1) = xy(ring[0], ring[i]); val (x2, y2) = xy(ring[0], ring[(i + 1) % ring.size]); val l = hypot(x2 - x1, y2 - y1)
            sx += (x1 + x2) / 2 * l; sy += (y1 + y2) / 2 * l; len += l
        }
        val m = key(lat(ring[0]) + sy / len / M_PER_DEG, lon(ring[0]) + sx / len / (M_PER_DEG * cos(Math.toRadians(lat(ring[0])))))
        val radius = ring.maxOf { dist(m, it) }
        // A large circuit through a town is never as even as a large roundabout
        if (radius > 30 && ring.minOf { dist(m, it) } < radius * 0.75) return null
        val onRing = ring.toHashSet()
        val roads = ring.flatMapIndexed { i, n ->
            edges[n].orEmpty().groupBy { it.to }.filterKeys { it !in onRing }.map { (to, e) ->
                val (x, y) = outward(edges, m, n, to, onRing, radius + REACH_M)
                Triple(e, x, y)
            }.sortedBy { (_, x, y) ->
                // Several roads at one point: the first one reached comes first
                val b = Math.toDegrees(atan2(x, y)); val (nx, ny) = xy(m, n)
                angleDiff(Math.toDegrees(atan2(nx, ny)), b) * if (clockwise) 1 else -1
            }.map { (e, x, y) -> Roundabout.Road(i, e.any { it.backward }, e.any { it.forward }, x, y, e[0].kind) }
        }
        val split = ring.any { n -> edges[n].orEmpty().any { it.to !in onRing && it.isRoad && dist(m, it.to) < radius * 0.8 } }
        return Roundabout(lat(m), lon(m), radius, clockwise, roads, split)
    }

    /** Where the road leaving the ring at [n] towards [to] is [far] from the middle [m] (or ends before). */
    private fun outward(edges: Map<Long, List<Edge>>, m: Long, n: Long, to: Long, onRing: Set<Long>, far: Double): Pair<Double, Double> {
        var from = n; var at = to
        repeat(60) {
            val p = xy(m, from); val q = xy(m, at)
            if (hypot(q.first, q.second) >= far) return crossing(p, q, far)
            val h = heading(from, at)
            val next = edges[at].orEmpty().filter { it.to != from && it.to !in onRing }.minByOrNull { abs(angleDiff(h, heading(at, it.to))) }
            if (next == null || abs(angleDiff(h, heading(at, next.to))) > 90) return q
            from = at; at = next.to
        }
        return xy(m, at)
    }

    private fun crossing(p: Pair<Double, Double>, q: Pair<Double, Double>, r: Double): Pair<Double, Double> {
        var lo = 0.0; var hi = 1.0
        repeat(20) { val t = (lo + hi) / 2; if (hypot(p.first + (q.first - p.first) * t, p.second + (q.second - p.second) * t) < r) lo = t else hi = t }
        return p.first + (q.first - p.first) * hi to p.second + (q.second - p.second) * hi
    }

    // Points as micro-degrees in one number: ways that meet share exactly the same point in the map file
    private fun key(lat: Double, lon: Double) = ((lat * 1e6).roundToLong() shl 32) or ((lon * 1e6).roundToLong() and 0xffffffffL)
    private fun lat(k: Long) = (k shr 32) / 1e6
    private fun lon(k: Long) = k.toInt() / 1e6
    private fun xy(o: Long, p: Long): Pair<Double, Double> =
        (lon(p) - lon(o)) * M_PER_DEG * cos(Math.toRadians(lat(o))) to (lat(p) - lat(o)) * M_PER_DEG
    private fun dist(a: Long, b: Long) = xy(a, b).let { hypot(it.first, it.second) }
    private fun heading(a: Long, b: Long) = xy(a, b).let { Math.toDegrees(atan2(it.first, it.second)) }
    internal const val M_PER_DEG = 111_195.0
}

/** The roundabouts a track goes through, in track direction or [reversed]: where, and which exit it takes. */
class TrackRoundabouts(track: Track, roundabouts: List<Roundabout>, reversed: Boolean = false) {
    val passes: List<RoundaboutPass>

    init {
        val cells = HashMap<Long, MutableList<Roundabout>>()
        fun cell(lat: Double, lon: Double) = floor(lat / CELL).toLong() * 1_000_003L + floor(lon / CELL).toLong()
        for (r in roundabouts) for (i in -1..1) for (j in -1..1) cells.getOrPut(cell(r.lat + i * CELL, r.lon + j * CELL)) { ArrayList(1) } += r
        val length = if (roundabouts.isEmpty()) 0.0 else track.lengthMeters
        val n = floor(length / STEP).toInt()
        val open = HashMap<Roundabout, MutableList<DoubleArray>>()
        val out = ArrayList<RoundaboutPass>()
        for (i in 0..n) {
            val along = i * STEP
            val p = track.poseAt(if (reversed) length - along else along)
            val near = cells[cell(p.lat, p.lon)]
            if (near == null && open.isEmpty()) continue
            for (r in (near.orEmpty() + open.keys).distinct()) {
                val x = (p.lon - r.lon) * RoundaboutFinder.M_PER_DEG * cos(Math.toRadians(r.lat)); val y = (p.lat - r.lat) * RoundaboutFinder.M_PER_DEG
                val inside = hypot(x, y) <= r.radiusM + RoundaboutFinder.REACH_M
                if (inside) open.getOrPut(r) { ArrayList() } += doubleArrayOf(along, x, y)
                if (!inside || i == n) open.remove(r)?.let { path -> pass(r, path, ended = !inside)?.let(out::add) }
            }
        }
        passes = out.sortedBy { it.startM }
    }

    fun nextAhead(doneM: Double): RoundaboutAhead? = passes.firstOrNull { it.endM > doneM }?.let { RoundaboutAhead(it, (it.startM - doneM).coerceAtLeast(0.0)) }

    /** The bends into, around and out of the roundabouts: no curves of their own, but a turn shortly before or after is one. */
    val bends: List<ClosedRange<Double>> get() = passes.map { it.startM - AROUND_M..it.endM + AROUND_M }

    /** [path]: along, x, y from the first to the last point near the ring; null if the track only passes by. */
    private fun pass(r: Roundabout, path: List<DoubleArray>, ended: Boolean): RoundaboutPass? {
        if (!ended || path[0][0] < STEP) return null // the track starts or ends here
        if (path.minOf { hypot(it[1], it[2]) } > r.radiusM + ON_RING_M) return null
        if (r.split && path.minOf { hypot(it[1], it[2]) } < r.radiusM * 0.5) return null
        val a = path.first(); val b = path.last()
        val enter = closest(r.roads.filter { it.enter }, a) ?: return null
        val leave = closest(r.roads.filter { it.leave }, b) ?: return null
        var exit: Int? = null
        if (enter.second && leave.second) {
            val points = r.roads.maxOf { it.order } + 1
            val entry = r.roads.indexOf(enter.first)
            // Riding order from the way in on; its own road comes last (turning round)
            val order = r.roads.withIndex().filter { it.value.leave && (it.value.counts || it.value === leave.first) }.sortedWith(compareBy({
                val o = it.value.order - enter.first.order
                if (o > 0 || o == 0 && it.index > entry) o else o + points
            }, { it.index })).map { it.value }
            // Both carriageways of a road may be mapped as open both ways: one exit all the same
            exit = order.takeWhile { it !== leave.first }.fold(emptyList<Roundabout.Road>()) { l, road -> if (l.lastOrNull()?.sameAs(road) == true) l else l + road }
                .let { if (it.lastOrNull()?.sameAs(leave.first) == true) it.size else it.size + 1 }
        }
        fun bearing(p: DoubleArray) = normalizeDegrees(Math.toDegrees(atan2(p[1], p[2])))
        val ring = path.filter { hypot(it[1], it[2]) <= r.radiusM + ON_RING_M }
        return RoundaboutPass(r, ring.first()[0], ring.last()[0], exit, bearing(a), bearing(b))
    }

    /** The road at [p] and whether it is clearly this one; null: there is none (a bridge over the roundabout). */
    private fun closest(roads: List<Roundabout.Road>, p: DoubleArray): Pair<Roundabout.Road, Boolean>? {
        val sorted = roads.map { it to hypot(it.x - p[1], it.y - p[2]) }.sortedBy { it.second }
        val best = sorted.firstOrNull()?.takeIf { it.second <= ROAD_M } ?: return null
        val second = sorted.drop(1).firstOrNull { !it.first.sameAs(best.first) }
        return best.first to (second == null || second.second - best.second >= CLEAR_M)
    }

    private companion object {
        const val STEP = 2.0
        const val AROUND_M = 30.0
        const val CELL = 0.002
        const val ON_RING_M = 10.0
        const val ROAD_M = 18.0
        const val CLEAR_M = 4.0
    }
}
