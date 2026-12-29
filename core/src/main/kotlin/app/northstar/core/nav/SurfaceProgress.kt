package app.northstar.core.nav

/** Surfaces in the two groups a rider plans with. Gravel, unpaved and trails are all [UNPAVED]; [UNKNOWN] is never counted as one of them. */
enum class SurfaceGroup {
    UNPAVED, PAVED, UNKNOWN;

    companion object {
        fun of(c: SurfaceClass?): SurfaceGroup = when (c) {
            SurfaceClass.PAVED -> PAVED
            SurfaceClass.GRAVEL, SurfaceClass.UNPAVED, SurfaceClass.TRAIL -> UNPAVED
            SurfaceClass.UNKNOWN, null -> UNKNOWN
        }
    }
}

/** Meters of a stretch by surface. */
data class SurfaceSplit(val unpavedM: Double, val pavedM: Double, val unknownM: Double) {
    val totalM: Double get() = unpavedM + pavedM + unknownM

    /** The unknown part is too long to leave it out where only paved and unpaved are shown. */
    val muchUnknown: Boolean get() = unknownM > totalM * MUCH_UNKNOWN

    private companion object { const val MUCH_UNKNOWN = 0.05 }
}

/** A stretch of the bar that stands for the whole track: [from]..[to] as fractions 0–1 in travel direction. */
data class SurfaceStretch(val from: Double, val to: Double, val group: SurfaceGroup)

/**
 * How much of a track is behind the rider and how much is still to come, by surface. [runs] follow each other without
 * gaps in track direction ([TrackSurface.runs]). Asked with every fix, so the sums are made once.
 */
class SurfaceProgress(private val runs: List<SurfaceRun>) {
    /** Meters by surface from the track's start to the start of run i; the last entry is the whole track. */
    private val before = Array(runs.size + 1) { SurfaceSplit(0.0, 0.0, 0.0) }.also { sums ->
        runs.forEachIndexed { i, r -> sums[i + 1] = sums[i].plus(SurfaceGroup.of(r.surface), r.endM - r.startM) }
    }
    val total: SurfaceSplit get() = before.last()

    /** Whether the map knows anything about the surface of this track. */
    val known: Boolean get() = total.unpavedM + total.pavedM > 0

    /** Behind the rider at [alongM] (track direction, as in [TrackMatch.alongM]). */
    fun done(alongM: Double, reversed: Boolean): SurfaceSplit = upTo(alongM).let { if (reversed) total - it else it }

    /** Still to come at [alongM]. */
    fun left(alongM: Double, reversed: Boolean): SurfaceSplit = done(alongM, !reversed)

    /** The whole track in at most [cells] stretches, each with the surface that prevails there, in travel direction. */
    fun stretches(cells: Int, reversed: Boolean): List<SurfaceStretch> {
        val length = total.totalM
        if (length <= 0 || cells < 1) return emptyList()
        val out = ArrayList<SurfaceStretch>()
        for (i in 0 until cells) {
            val cell = if (reversed) cells - 1 - i else i
            val s = upTo(length * (cell + 1) / cells) - upTo(length * cell / cells)
            val group = when {
                s.unpavedM >= s.pavedM && s.unpavedM >= s.unknownM -> SurfaceGroup.UNPAVED
                s.pavedM >= s.unknownM -> SurfaceGroup.PAVED
                else -> SurfaceGroup.UNKNOWN
            }
            val to = (i + 1.0) / cells
            if (out.lastOrNull()?.group == group) out[out.size - 1] = out.last().copy(to = to) else out += SurfaceStretch(i.toDouble() / cells, to, group)
        }
        return out
    }

    private fun upTo(alongM: Double): SurfaceSplit {
        if (runs.isEmpty() || !(alongM > runs[0].startM)) return before[0]
        var lo = 0; var hi = runs.size - 1
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (runs[mid].endM < alongM) lo = mid + 1 else hi = mid }
        return before[lo].plus(SurfaceGroup.of(runs[lo].surface), minOf(alongM, runs[lo].endM) - runs[lo].startM)
    }

    private fun SurfaceSplit.plus(group: SurfaceGroup, m: Double) = when (group) {
        SurfaceGroup.UNPAVED -> copy(unpavedM = unpavedM + m)
        SurfaceGroup.PAVED -> copy(pavedM = pavedM + m)
        SurfaceGroup.UNKNOWN -> copy(unknownM = unknownM + m)
    }

    // Differences of sums: rounding must not show as "-0.0 km"
    private operator fun SurfaceSplit.minus(o: SurfaceSplit) = SurfaceSplit(
        (unpavedM - o.unpavedM).coerceAtLeast(0.0), (pavedM - o.pavedM).coerceAtLeast(0.0), (unknownM - o.unknownM).coerceAtLeast(0.0),
    )
}
