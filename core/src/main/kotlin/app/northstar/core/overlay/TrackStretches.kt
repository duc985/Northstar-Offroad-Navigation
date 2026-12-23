package app.northstar.core.overlay

import app.northstar.core.gpx.Track
import app.northstar.core.nav.poseAt

/** Part of a track, in meters along it. */
data class Stretch(val startM: Double, val endM: Double)

/** Where a track runs along the lines of an overlay (e.g. byways), and where to put dots on these parts. */
object TrackStretches {
    /** Distance between two looks at the overlay. */
    const val STEP_M = 15.0

    /** Shorter parts are left out: the track only crosses the line there. */
    const val MIN_LENGTH_M = 90.0

    /** Shorter gaps are closed: a recorded track wanders off the line for a moment. */
    const val MAX_GAP_M = 60.0

    /** The parts of [track] where [onLine] (latitude, longitude) holds. */
    fun find(track: Track, onLine: (Double, Double) -> Boolean): List<Stretch> {
        val points = track.points; val cum = track.cumulativeMeters
        val runs = ArrayList<Stretch>()
        var start = Double.NaN; var last = 0.0
        fun look(d: Double, lat: Double, lon: Double) {
            if (!onLine(lat, lon)) return
            if (start.isNaN()) start = d
            else if (d - last > MAX_GAP_M) { runs += Stretch(start, last); start = d }
            last = d
        }
        look(0.0, points[0].lat, points[0].lon)
        var next = STEP_M
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]; val len = cum[i] - cum[i - 1]
            while (next <= cum[i]) {
                val f = if (len > 0) (next - cum[i - 1]) / len else 0.0
                look(next, a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
                next += STEP_M
            }
        }
        if (!start.isNaN()) runs += Stretch(start, last)
        return runs.filter { it.endM - it.startM >= MIN_LENGTH_M }
    }

    /**
     * Dots every [spacingM] on the [stretches] as latitude, longitude, … – at fixed places along the track, so they
     * don't move while riding. A stretch too short for that gets one in its middle. Never more than [MAX_DOTS].
     */
    fun dots(track: Track, stretches: List<Stretch>, spacingM: Double): DoubleArray {
        require(spacingM > 0) { "spacing" }
        val spacing = maxOf(spacingM, stretches.sumOf { it.endM - it.startM } / MAX_DOTS)
        val at = ArrayList<Double>()
        for (s in stretches) {
            var k = Math.ceil(s.startM / spacing)
            if (k * spacing > s.endM) at += (s.startM + s.endM) / 2
            while (k * spacing <= s.endM) at += k++ * spacing
        }
        return DoubleArray(at.size * 2).also { out ->
            at.forEachIndexed { i, d -> track.poseAt(d).let { out[2 * i] = it.lat; out[2 * i + 1] = it.lon } }
        }
    }

    const val MAX_DOTS = 20_000
}
