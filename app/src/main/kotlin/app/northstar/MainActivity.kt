package app.northstar

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.core.os.BundleCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.northstar.gpx.IncomingFile
import app.northstar.modules.Modules
import app.northstar.screen.FrameMonitor
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.screen.MapScreen
import android.view.MotionEvent
import app.northstar.screen.zoomKeys
import app.northstar.routing.RouteNavigator
import app.northstar.settings.Settings
import app.northstar.settings.SettingsSync
import app.northstar.settings.applyUnits
import app.northstar.ui.NorthstarDarkTheme
import kotlinx.coroutines.launch

/**
 * The only screen. Handles what comes from outside – shared/opened GPX files, hardware keys, "Quit" from
 * the notification, full screen – and shows [MapScreen] (see package app.northstar.screen).
 */
class MainActivity : ComponentActivity() {

    /** GPX file opened/shared from another app that still has to be imported. */
    private val incomingGpx: MutableState<Uri?> = mutableStateOf(null)

    /** Stands for this screen in [RouteNavigator.screen]. */
    private val routeScreen = Any()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app's start work, in case it still waited for the device to be unlocked (early autostart)
        (application as NorthstarApp).ensureStarted()
        RouteNavigator.screen = routeScreen
        // Again at every start of the screen: the units or the device's region may have changed
        Settings(this).applyUnits(this)
        enableEdgeToEdge()
        // "Quit" in the notification goes to the (non-exported) service, which tells us to close
        lifecycleScope.launch { LocationHub.quit.collect { finishAndRemoveTask() } }
        // Drawing statistics for modules that ask for them (ride log) – only while Northstar is visible
        val frames = FrameMonitor(window)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                try { Modules.wantFrameStats.collect { if (it) frames.start() else frames.stop() } } finally { frames.stop() }
            }
        }
        // Full screen: hide status/navigation bars, swipe to show them briefly
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (savedInstanceState == null) handleIntent(intent, running = false)
        // A file shared before a map exists waits until the map screen is there – also across recreation
        savedInstanceState?.let { BundleCompat.getParcelable(it, KEY_PENDING_GPX, Uri::class.java) }?.let { incomingGpx.value = it }
        setContent {
            NorthstarDarkTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MapScreen(incomingGpx)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        incomingGpx.value?.let { outState.putParcelable(KEY_PENDING_GPX, it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, running = true)
    }

    // Keys and joystick of a Bluetooth remote go to the modules first – here and in every popup (RemoteKeyRouter).
    // RestrictedApi: lint false positive – androidx.core's ComponentActivity marks its override @RestrictTo, yet this
    // is the public Activity.dispatchKeyEvent
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = RemoteKeyRouter.key(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean = RemoteKeyRouter.motion(ev) || super.dispatchGenericMotionEvent(ev)

    // A popup (dialog, menu sheet) took the focus: its keys go through RemoteKeyRouter too
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) RemoteKeyRouter.inFront() else window.decorView.post { RemoteKeyRouter.attachToPopups() }
    }

    // Volume keys zoom the map (usable with gloves and in rain; Northstar makes no sounds anyway)
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> { zoomKeys.tryEmit(+1); true }
        KeyEvent.KEYCODE_VOLUME_DOWN -> { zoomKeys.tryEmit(-1); true }
        else -> super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || super.onKeyUp(keyCode, event)

    // "Exit": closed for the rider from now on. Android may destroy the screen only seconds later; a route that started in
    // between would be gone at the next start, without the question
    override fun onPause() {
        if (isFinishing) leaveRoutes()
        super.onPause()
    }

    override fun onStop() {
        SettingsSync.leaving(this)
        super.onStop()
    }

    private fun leaveRoutes() { if (RouteNavigator.screen === routeScreen) RouteNavigator.screen = null }

    override fun onDestroy() {
        // App is really finishing (not just rotated/covered) → stop the GPS service too
        if (isFinishing) {
            NavService.stop(this)
            leaveRoutes()
        }
        super.onDestroy()
    }

    /** [running]: the screen was already there, the intent is a new one. */
    private fun handleIntent(intent: Intent?, running: Boolean) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        // Only content:// – a file:// URI from another app could point at Northstar's own private files
        if (intent == null || uri == null || uri.scheme != "content") return
        // A task restarted from recents or after the app was killed brings its first intent again – by
        // then the read grant of that file is gone ("no access to content://…"): import each share once,
        // but the same file again if the rider opens it again
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val prefs = getSharedPreferences("import", MODE_PRIVATE)
        val wanted = IncomingFile.isWanted(uri.toString(), prefs.getString("lastShare", null), running) {
            checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
        }
        if (!wanted) return
        prefs.edit().putString("lastShare", uri.toString()).apply()
        incomingGpx.value = uri
    }

    private companion object {
        const val KEY_PENDING_GPX = "pendingGpx"
    }
}
