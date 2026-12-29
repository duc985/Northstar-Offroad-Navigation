package app.northstar.core.overlay

import app.northstar.core.nav.SurfaceClass
import app.northstar.core.nav.SurfaceRun
import kotlin.math.max
import kotlin.math.min

/**
 * "Track by surface": where a track leaves the asphalt, blocks in the color of the surface lie on it, with the track's
 * own color between them. Paved and unknown stretches stay as they are. Blocks sit at fixed distances along the track,
 * so they don't move while the map does.
 */
object SurfaceBlocks {
    /** Share of a block's stretch from which it counts as off-road: a short trail must not vanish when zoomed out. */
    private const val OFFROAD_FROM = 1 / 3.0
    /** Colors closer than this (distance in RGB) can't be told apart on a narrow line. */
    private const val CLASH = 110

    /** The off-road surface to show for [fromM]..[toM] of a track, null = none. [runs] follow each other without gaps. */
    fun surfaceOf(runs: List<SurfaceRun>, fromM: Double, toM: Double): SurfaceClass? {
        if (runs.isEmpty() || toM <= fromM) return null
        var lo = 0; var hi = runs.size - 1
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (runs[mid].endM <= fromM) lo = mid + 1 else hi = mid }
        var gravel = 0.0; var unpaved = 0.0; var trail = 0.0
        while (lo < runs.size && runs[lo].startM < toM) {
            val r = runs[lo++]
            val m = max(0.0, min(r.endM, toM) - max(r.startM, fromM))
            when (r.surface) {
                SurfaceClass.GRAVEL -> gravel += m
                SurfaceClass.UNPAVED -> unpaved += m
                SurfaceClass.TRAIL -> trail += m
                SurfaceClass.PAVED, SurfaceClass.UNKNOWN -> {}
            }
        }
        if (gravel + unpaved + trail < (toM - fromM) * OFFROAD_FROM) return null
        // As much of both: the rougher one
        return if (trail >= unpaved && trail >= gravel) SurfaceClass.TRAIL else if (unpaved >= gravel) SurfaceClass.UNPAVED else SurfaceClass.GRAVEL
    }

    /** [surface] color for a block on a track of color [track]; a lighter or darker shade if the two look alike. */
    fun color(surface: Int, track: Int): Int {
        if (distance2(surface, track) >= CLASH * CLASH) return surface
        val light = shade(surface) { it + (255 - it) * 3 / 5 }
        val dark = shade(surface) { it / 2 }
        return if (distance2(light, track) >= distance2(dark, track)) light else dark
    }

    /**
     * The part of the line (x0,y0)–(x1,y1) inside the screen ([margin] around it) as fractions 0–1 in [out]; false if
     * none is. A long straight line of a sparse track would otherwise get blocks far beyond the screen.
     */
    fun visiblePart(x0: Double, y0: Double, x1: Double, y1: Double, w: Double, h: Double, margin: Double, out: DoubleArray): Boolean {
        out[0] = 0.0; out[1] = 1.0
        return clip(x0, x1 - x0, -margin, w + margin, out) && clip(y0, y1 - y0, -margin, h + margin, out)
    }

    private fun clip(start: Double, delta: Double, low: Double, high: Double, out: DoubleArray): Boolean {
        if (delta == 0.0) return start in low..high
        val a = (low - start) / delta; val b = (high - start) / delta
        out[0] = max(out[0], min(a, b)); out[1] = min(out[1], max(a, b))
        return out[0] < out[1]
    }

    private fun distance2(a: Int, b: Int): Int {
        fun d(shift: Int) = (a shr shift and 255) - (b shr shift and 255)
        return d(16) * d(16) + d(8) * d(8) + d(0) * d(0)
    }

    private inline fun shade(argb: Int, part: (Int) -> Int): Int =
        (argb and 0xFF000000.toInt()) or (part(argb shr 16 and 255) shl 16) or (part(argb shr 8 and 255) shl 8) or part(argb and 255)
}
