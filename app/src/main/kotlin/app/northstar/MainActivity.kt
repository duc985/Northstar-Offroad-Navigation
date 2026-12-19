package app.northstar

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import app.northstar.modules.Modules
import app.northstar.screen.FrameMonitor
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.screen.MapScreen
import app.northstar.screen.REMOTE_SCAN_CODE
import app.northstar.core.remote.StickKeys
import android.view.InputDevice
import android.view.MotionEvent
import app.northstar.screen.zoomKeys
import app.northstar.settings.Settings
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app's start work, in case it still waited for the device to be unlocked (early autostart)
        (application as NorthstarApp).ensureStarted()
        // Again at every start of the screen: the units or the device's region may have changed
        Settings(this).applyUnits()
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
        if (savedInstanceState == null) handleIntent(intent)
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
        handleIntent(intent)
    }

    // Keys of a Bluetooth remote go to the modules first (not the keys Northstar sends itself in the remote's menu mode)
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.scanCode != REMOTE_SCAN_CODE && event.action != KeyEvent.ACTION_MULTIPLE) {
            val down = event.action == KeyEvent.ACTION_DOWN
            if (down && event.repeatCount == 0) {
                Modules.onInputSeen("key ${event.keyCode} ${KeyEvent.keyCodeToString(event.keyCode)} · scan ${event.scanCode} · ${event.device?.name ?: "?"}")
            }
            if (Modules.onKey(event.keyCode, down)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    // A remote whose joystick is a gamepad hat/stick (positions, not arrow keys): turned into arrow keys
    private val stick = StickKeys()

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_JOYSTICK) && ev.action == MotionEvent.ACTION_MOVE) {
            var x = ev.getAxisValue(MotionEvent.AXIS_HAT_X); var y = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
            if (x == 0f && y == 0f) { x = ev.getAxisValue(MotionEvent.AXIS_X); y = ev.getAxisValue(MotionEvent.AXIS_Y) }
            val keys = stick.update(x, y)
            if (keys.isNotEmpty()) {
                Modules.onInputSeen("joystick x=%.1f y=%.1f · %s".format(x, y, ev.device?.name ?: "?"))
                var handled = false
                for ((code, down) in keys) handled = Modules.onKey(code, down) || handled
                if (handled) return true
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    // Volume keys zoom the map (usable with gloves and in rain; Northstar makes no sounds anyway)
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> { zoomKeys.tryEmit(+1); true }
        KeyEvent.KEYCODE_VOLUME_DOWN -> { zoomKeys.tryEmit(-1); true }
        else -> super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || super.onKeyUp(keyCode, event)

    override fun onDestroy() {
        // App is really finishing (not just rotated/covered) → stop the GPS service too
        if (isFinishing) NavService.stop(this)
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        // Only content:// – a file:// URI from another app could point at Northstar's own private files
        if (intent == null || uri == null || uri.scheme != "content") return
        // A task restarted from recents or after the app was killed brings its first intent again – by
        // then the read grant of that file is gone ("no access to content://…"): import each share once
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val prefs = getSharedPreferences("import", MODE_PRIVATE)
        if (prefs.getString("lastShare", null) == uri.toString()) return
        prefs.edit().putString("lastShare", uri.toString()).apply()
        incomingGpx.value = uri
    }

    private companion object {
        const val KEY_PENDING_GPX = "pendingGpx"
    }
}
