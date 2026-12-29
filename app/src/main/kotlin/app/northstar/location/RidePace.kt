package app.northstar.location

import app.northstar.core.nav.ArrivalEstimator
import app.northstar.core.nav.SurfaceGroup
import app.northstar.core.nav.SurfaceSplit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** The rider's pace on paved and unpaved stretches of the followed track, learnt with every fix, also with the screen off. */
object RidePace {
    private val estimator = ArrivalEstimator()

    fun init() {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            LocationHub.state.filterNotNull().collect { s ->
                // A simulated or replayed ride says nothing about today's pace
                val on = if (s.fix.simulated || s.match?.offTrack != false) null else SurfaceGroup.of(s.surface)
                estimator.update(s.speedMps, s.fix.receivedAtMs, on)
            }
        }
    }

    /** Seconds of riding for what is [left], breaks not included. */
    fun secondsFor(left: SurfaceSplit): Double = estimator.secondsFor(left)
}
