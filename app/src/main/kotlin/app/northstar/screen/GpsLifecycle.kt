package app.northstar.screen

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.northstar.core.nav.LastFix
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.map.NorthstarMap
import app.northstar.modules.Modules
import app.northstar.ui.batteryState
import kotlinx.coroutines.delay

/** Without a new fix for longer than this, GPS is considered lost. */
internal const val GPS_TIMEOUT_MS = LastFix.CURRENT_MS

/** Permission, location switch, GPS reception, battery and the clock – refreshed every second. */
@Stable
internal class GpsStatus(context: Context) {
    var hasPermission by mutableStateOf(locationGranted(context))
        internal set
    /** Location switched on in Android. */
    var locationOn by mutableStateOf(true)
        internal set
    /** The device has a GPS receiver. */
    var hasReceiver by mutableStateOf(true)
        internal set
    /** A fix arrived recently. */
    var gpsOk by mutableStateOf(false)
        internal set
    var nowMs by mutableLongStateOf(System.currentTimeMillis())
        internal set
    /** Battery level (%) and charging. */
    var battery by mutableStateOf(batteryState(context))
        internal set
}

/** False only if the device says so: without a GPS receiver Android has no GPS provider. */
internal fun hasGps(manager: LocationManager?): Boolean = manager == null || LocationManager.GPS_PROVIDER in manager.allProviders

internal fun locationGranted(c: Context) =
    ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/**
 * Asks for the permissions, runs the GPS service while it is needed and keeps [GpsStatus] current.
 * In the background without a followed track (and nothing else needing GPS) the service pauses
 * (battery); back in front it runs again. [followingTrack]: a track is followed.
 */
@Composable
internal fun rememberGpsStatus(map: NorthstarMap, camera: MapCamera, followingTrack: Boolean): GpsStatus {
    val context = LocalContext.current
    val activity = context as Activity
    val gps = remember { GpsStatus(context) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // The result only contains the requested permissions (e.g. only notifications) → re-check location
        gps.hasPermission = locationGranted(context)
    }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            if (!gps.hasPermission) add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }
    LaunchedEffect(gps.hasPermission) { if (gps.hasPermission) NavService.start(context) }

    // In the background: keep GPS only for a followed track, a simulation or a module that needs it
    val simulating by LocationHub.simulating.collectAsState()
    val modulesNeedGps by Modules.keepsGpsRunning.collectAsState(false)
    val keepRunning by rememberUpdatedState(followingTrack || simulating || modulesNeedGps)
    DisposableEffect(activity) {
        val lifecycle = (activity as ComponentActivity).lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // Closed or covered right after opening, with a followed track or a recording: GPS has to run all the same
                Lifecycle.Event.ON_PAUSE -> if (keepRunning) NavService.startNow(context)
                Lifecycle.Event.ON_STOP ->
                    if (!keepRunning && !activity.isChangingConfigurations && !activity.isFinishing) NavService.stop(context)
                Lifecycle.Event.ON_START -> if (gps.hasPermission) NavService.start(context)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Once per second: clock, GPS state, auto-resume of follow mode
    LaunchedEffect(Unit) {
        var tick = 0
        val locationManager = context.getSystemService(LocationManager::class.java)
        while (true) {
            gps.nowMs = System.currentTimeMillis()
            // Location switched off in Android / permission granted later in the system settings
            gps.locationOn = locationManager?.isLocationEnabled != false
            if (!gps.hasPermission) gps.hasPermission = locationGranted(context)
            val elapsed = SystemClock.elapsedRealtime()
            val s = LocationHub.state.value
            if (s == null) gps.hasReceiver = hasGps(locationManager)
            // When it really arrived – a replayed fix carries the ride's time
            gps.gpsOk = s != null && elapsed - LocationHub.publishedAtMs < GPS_TIMEOUT_MS
            map.setGpsState(s?.fix?.accuracyM, s != null && !gps.gpsOk)
            camera.autoResume(s, gps.gpsOk, elapsed)
            if (tick++ % 60 == 0) gps.battery = batteryState(context)
            delay(1000)
        }
    }
    return gps
}
