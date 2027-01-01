package app.northstar.fuel

import app.northstar.core.GeoPoint
import app.northstar.core.destination
import app.northstar.core.nav.GpsFix
import app.northstar.location.Navigation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** A simulated or replayed ride is no ride: [km] of a counter stay, and count on with the next real one. Called at the end of its test. */
internal fun assertOnlyRealRidesCount(km: () -> List<Double>) {
    var clock = 0L
    /** 1 km in 40 fixes; slow enough that the collector sees every one. */
    fun ride(simulated: Boolean) = runBlocking {
        for (i in 0..40) {
            clock += 1000
            val p = destination(GeoPoint(30.0, -40.0), 0.0, i * 25.0)
            Navigation.onFix(GpsFix(p.lat, p.lon, 25.0, 0.0, 4.0, 1_800_000_000_000L + clock, simulated = simulated, receivedAtMs = clock))
            delay(5)
        }
    }
    val before = km()
    ride(simulated = true)
    runBlocking { delay(200) }
    assertEquals(before, km())
    clock += 60_000
    ride(simulated = false)
    // A fix may be skipped on a busy machine, the distance stays the same: the next one counts from the last seen
    val counted = runBlocking { withTimeoutOrNull(5_000) { while (km().zip(before).any { (a, b) -> a - b < 0.9 }) delay(5) } }
    assertNotNull(counted, "${km()} after $before")
}
