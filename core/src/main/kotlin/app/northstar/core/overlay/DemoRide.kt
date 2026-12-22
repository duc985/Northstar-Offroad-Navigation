package app.northstar.core.overlay

import app.northstar.core.nav.GpsFix
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/** A simulated ride along a line, one fix per second at a steady speed – to look at a pack without being there. */
object DemoRide {
    private const val M_PER_DEG = 111_320.0
    private const val MAX_FIXES = 3_600

    fun fixes(line: List<Pair<Double, Double>>, speedMps: Double = 10.0): List<GpsFix> {
        require(speedMps > 0) { "speed" }
        val out = ArrayList<GpsFix>()
        var next = 0.0 // metres until the next fix
        for (i in 0 until line.size - 1) {
            val (lat0, lon0) = line[i]; val (lat1, lon1) = line[i + 1]
            val dx = (lon1 - lon0) * M_PER_DEG * cos((lat0 + lat1) / 2 * PI / 180); val dy = (lat1 - lat0) * M_PER_DEG
            val len = hypot(dx, dy)
            if (len <= 0.0) continue
            val bearing = (atan2(dx, dy) * 180 / PI + 360) % 360
            while (next <= len && out.size < MAX_FIXES) {
                val f = next / len
                out += GpsFix(lat0 + (lat1 - lat0) * f, lon0 + (lon1 - lon0) * f, speedMps, bearing, 4.0, out.size * 1000L, simulated = true)
                next += speedMps
            }
            next -= len
        }
        return out
    }
}
