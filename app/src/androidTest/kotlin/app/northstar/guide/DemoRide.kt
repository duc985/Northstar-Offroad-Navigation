package app.northstar.guide

import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.SystemClock
import app.northstar.core.GeoPoint
import app.northstar.core.distanceMeters
import app.northstar.core.gpx.TrackPoint
import kotlin.concurrent.thread
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * A ride along a line as the device's GPS (test provider, once a second): the app shows it like a real ride, without the
 * marks of its own simulation. Needs `appops set … android:mock_location allow` (tools/guide-screenshots.sh).
 */
internal class DemoRide(context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var points: List<TrackPoint> = emptyList()
    private var along = DoubleArray(0)
    @Volatile private var atM = 0.0
    @Volatile private var speed = 0.0
    @Volatile private var asideM = 0.0
    @Volatile private var running = true

    init {
        runCatching { manager.removeTestProvider(GPS) }
        val gps = ProviderProperties.Builder().setHasAltitudeSupport(true).setHasSpeedSupport(true).setHasBearingSupport(true)
            .setAccuracy(ProviderProperties.ACCURACY_FINE).build()
        manager.addTestProvider(GPS, gps)
        manager.setTestProviderEnabled(GPS, true)
    }

    /** From now on [startM] along [line] with [kmh], [asideM] to the right of it. */
    @Synchronized
    fun ride(line: List<TrackPoint>, startM: Double, kmh: Double = 34.0, asideM: Double = 0.0) {
        points = line
        along = DoubleArray(line.size)
        for (i in 1 until line.size) along[i] = along[i - 1] + distanceMeters(line[i - 1].geo(), line[i].geo())
        atM = startM; speed = kmh / 3.6; this.asideM = asideM
    }

    fun start() = thread(name = "demo-ride", isDaemon = true) {
        while (running) {
            // A provider the system takes back for a moment must not end the ride
            runCatching { manager.setTestProviderLocation(GPS, next()) }.onFailure { android.util.Log.w("Guide", "position", it) }
            SystemClock.sleep(1_000)
        }
    }

    fun stop() { running = false; runCatching { manager.removeTestProvider(GPS) } }

    @Synchronized
    private fun next(): Location {
        val i = along.indexOfFirst { it > atM }.let { if (it < 0) points.lastIndex else it }
        val a = points[i - 1]; val b = points[i]
        val part = ((atM - along[i - 1]) / (along[i] - along[i - 1]).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
        val east = (b.lon - a.lon) * cos(Math.toRadians(a.lat)); val north = b.lat - a.lat
        val course = atan2(east, north)
        val side = course + Math.PI / 2
        val lat = a.lat + north * part + asideM * cos(side) / M_PER_DEG
        val lon = a.lon + (b.lon - a.lon) * part + asideM * sin(side) / (M_PER_DEG * cos(Math.toRadians(a.lat)))
        atM += speed
        return Location(GPS).apply {
            latitude = lat; longitude = lon
            accuracy = 4f; altitude = 372.0; verticalAccuracyMeters = 5f
            speed = this@DemoRide.speed.toFloat(); bearing = ((Math.toDegrees(course) + 360) % 360).toFloat()
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
    }

    private fun TrackPoint.geo() = GeoPoint(lat, lon)

    private companion object {
        const val GPS = LocationManager.GPS_PROVIDER
        const val M_PER_DEG = 111_320.0
    }
}
