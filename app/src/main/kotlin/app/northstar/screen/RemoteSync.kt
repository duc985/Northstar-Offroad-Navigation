package app.northstar.screen

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import app.northstar.core.remote.RemoteAction
import app.northstar.core.remote.RemoteButton
import app.northstar.map.NorthstarMap
import app.northstar.modules.Modules
import app.northstar.settings.Settings

/**
 * Marks key events Northstar sends itself for the remote's menu mode (scan code), so they reach the buttons
 * instead of going back to the remote module.
 */
internal const val REMOTE_SCAN_CODE = 0x7E1

/**
 * Carries out what a remote control (module "Handlebar remote") asks for: zoom, pan, recenter, north-up – and
 * in menu mode moves the focus frame over the buttons. Menu mode hands arrow/Enter/Back keys to Northstar's window
 * in front (dashboard, menu sheet or dialog), so the buttons' own key handling does the rest.
 */
@Composable
internal fun RemoteSync(camera: MapCamera, map: NorthstarMap, settings: Settings, dialogs: MapDialogs, onWaypoint: () -> Unit) {
    val focus = LocalFocusManager.current
    val activity = LocalContext.current as Activity
    LaunchedEffect(map) {
        Modules.host.remoteActions.collect { a ->
            when (a) {
                RemoteAction.ZoomIn -> camera.manualZoom(+1)
                RemoteAction.ZoomOut -> camera.manualZoom(-1)
                is RemoteAction.Pan -> { camera.lookElsewhere(); map.panBy(a.dx, a.dy) }
                // A: map moved away (crosshair shown) → point menu for the crosshair; A again (menu open or not
                // moved) → back to the position
                RemoteAction.Recenter -> when {
                    !camera.follow && dialogs.location == null -> dialogs.openPoint(map, map.center)
                    else -> { dialogs.closePoint(map); camera.resumeFollow() }
                }
                // B closes the point menu; otherwise track-up ↔ north-up
                RemoteAction.ToggleNorthUp ->
                    if (dialogs.location != null) dialogs.closePoint(map) else camera.toggleTrackUp(settings.compassWhenStanding)
                // B held: waypoint here (riding aid "Waypoint button", Settings › Functions)
                RemoteAction.MarkWaypoint -> if (settings.markWaypoint) onWaypoint()
                is RemoteAction.MenuMode -> if (a.on) sendKey(activity, KeyEvent.KEYCODE_DPAD_DOWN) else focus.clearFocus(force = true)
                is RemoteAction.Focus -> when (a.button) {
                    RemoteButton.UP -> sendKey(activity, KeyEvent.KEYCODE_DPAD_UP)
                    RemoteButton.DOWN -> sendKey(activity, KeyEvent.KEYCODE_DPAD_DOWN)
                    RemoteButton.LEFT -> sendKey(activity, KeyEvent.KEYCODE_DPAD_LEFT)
                    // Button by button (remotes without a joystick): Tab, Shift+Tab
                    RemoteButton.NEXT -> sendKey(activity, KeyEvent.KEYCODE_TAB)
                    RemoteButton.PREVIOUS -> sendKey(activity, KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
                    else -> sendKey(activity, KeyEvent.KEYCODE_DPAD_RIGHT)
                }
                RemoteAction.Select -> sendKey(activity, KeyEvent.KEYCODE_DPAD_CENTER)
                // Back only closes something open (menu panel, dialog) – never Northstar itself
                RemoteAction.Back -> {
                    val back = (activity as ComponentActivity).onBackPressedDispatcher
                    when {
                        frontWindow(activity) !== activity.window.decorView -> sendKey(activity, KeyEvent.KEYCODE_BACK)
                        back.hasEnabledCallbacks() -> back.onBackPressed()
                    }
                }
            }
        }
    }
}

/** Northstar's window that has the input focus: a dialog or the menu sheet if one is open, else the activity. */
private fun frontWindow(activity: Activity): View =
    runCatching { WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() } }.getOrNull()
        ?: activity.window.decorView

/** A key press (down + up) in the front window; leaves touch mode first so buttons can take the focus frame. */
private fun sendKey(activity: Activity, code: Int, meta: Int = 0) {
    val target = frontWindow(activity)
    runCatching {
        // Keys only reach the buttons through a focused view of the window
        if (target.isInTouchMode) target.requestFocusFromTouch() else if (!target.hasFocus()) target.requestFocus()
        val t = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            target.dispatchKeyEvent(KeyEvent(t, t, action, code, 0, meta, -1, REMOTE_SCAN_CODE))
        }
    }.onFailure { Log.w("Remote", "key $code not delivered", it) }
}
