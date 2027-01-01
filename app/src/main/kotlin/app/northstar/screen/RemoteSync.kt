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
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import app.northstar.core.remote.DoublePress
import app.northstar.core.remote.RemoteAction
import app.northstar.core.remote.RemoteButton
import app.northstar.core.remote.WheelAction
import app.northstar.core.remote.WheelInput
import app.northstar.map.NorthstarMap
import app.northstar.module.RemotePress
import app.northstar.modules.Modules
import app.northstar.settings.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Marks key events Northstar sends itself for the remote's menu mode (scan code), so they reach the buttons
 * instead of going back to the remote module.
 */
internal const val REMOTE_SCAN_CODE = 0x7E1

/** So long after a dialog has closed the focus may come back by itself. */
private const val FOCUS_BACK_MS = 1_000L

/** Lists (menu, dialogs): the rocker moves the frame this many buttons further. */
private const val PAGE_STEPS = 5

/**
 * Carries out what a remote control (module "Handlebar remote") asks for. On the map alone the joystick moves the map.
 * On the dashboards, in the menu and in every dialog it moves the yellow frame over the buttons, one step per
 * deflection ([RemoteAction.Pan.step]); A presses the framed button, B goes back or takes the frame away. Menu mode does the
 * same on the map. The keys go to Northstar's window in front, so the buttons' own key handling does the rest.
 */
@Composable
internal fun RemoteSync(camera: MapCamera, map: NorthstarMap, settings: Settings, dialogs: MapDialogs, tracks: TrackController, frame: RemoteFrame, onWaypoint: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val input = LocalInputModeManager.current
    val worker = remember(activity, frame) { FrameKeys(activity, frame) }
    // Dashboard: the frame goes away by itself, and at once when the rider touches the screen
    LaunchedEffect(frame.dashboard.framed, worker.lastKey, worker.menuMode, worker.onMap) {
        if ((frame.dashboard.framed || worker.onMap) && !worker.menuMode) { delay(FRAME_VISIBLE_MS); worker.hide() }
    }
    LaunchedEffect(input) {
        snapshotFlow { input.inputMode }.collect { if (it == InputMode.Touch) worker.touched() }
    }
    // The map alone has no frame. But when a dialog closes that was used with the joystick, Android gives the focus to the
    // first button on the map (often a fuel card), and it would look chosen
    val window = LocalWindowInfo.current
    LaunchedEffect(window, frame) {
        snapshotFlow { window.isWindowFocused }.collectLatest { front ->
            if (front && frame.area == null && !worker.menuMode && !worker.onMap) withTimeoutOrNull(FOCUS_BACK_MS) {
                snapshotFlow { frame.dashboard.framed }.first { it }
                frame.hide()
            }
        }
    }
    LaunchedEffect(map) {
        // The point menu: A right after opening it goes back to the position; once the joystick was used, A presses the framed button
        var usedFor: Any? = null
        val twice = DoublePress()
        Modules.host.remoteActions.collect { a ->
            val popup = frontWindow(activity) !== activity.window.decorView
            val point = dialogs.location
            if (a != RemoteAction.Recenter) twice.forget()
            if (!popup && !frame.menuShown) worker.dropAndroidsFrame()
            when (a) {
                RemoteAction.ZoomIn -> if ((popup && point == null) || frame.menuShown) worker.page(RemoteButton.UP, popup) else camera.manualZoom(+1)
                RemoteAction.ZoomOut -> if ((popup && point == null) || frame.menuShown) worker.page(RemoteButton.DOWN, popup) else camera.manualZoom(-1)
                is RemoteAction.Pan -> when {
                    !popup && frame.area == null -> { camera.panned(); map.panBy(a.dx, a.dy) }
                    a.step -> {
                        usedFor = point
                        worker.step(
                            when {
                                a.dy < 0 -> RemoteButton.UP
                                a.dy > 0 -> RemoteButton.DOWN
                                a.dx < 0 -> RemoteButton.LEFT
                                else -> RemoteButton.RIGHT
                            },
                            popup,
                        )
                    }
                }
                is RemoteAction.Wheel -> {
                    val onButtons = popup || frame.menuShown || frame.area?.framed == true || worker.onMap
                    if (!onButtons && !frame.parked) frame.hide() // on the map alone too, else a button there keeps Android's frame
                    when (WheelInput.action(a.key, onButtons)) {
                        WheelAction.ZOOM_IN -> camera.manualZoom(+1)
                        WheelAction.ZOOM_OUT -> camera.manualZoom(-1)
                        WheelAction.SHOW_FRAME -> worker.showFrame()
                        WheelAction.NEXT -> { usedFor = point; worker.step(RemoteButton.NEXT, popup) }
                        WheelAction.PREVIOUS -> { usedFor = point; worker.step(RemoteButton.PREVIOUS, popup) }
                        WheelAction.PRESS -> if (point != null && usedFor !== point) { dialogs.closePoint(map); camera.resumeFollow() } else worker.press(popup)
                        WheelAction.BACK -> when {
                            point != null -> dialogs.closePoint(map)
                            popup -> popupBack(activity)
                            frame.menuShown -> back(activity)
                            else -> worker.hide()
                        }
                        // A map moved by hand comes back to the position first
                        WheelAction.COMPASS -> if (!camera.follow) camera.resumeFollow() else camera.toggleTrackUp(settings.compassWhenStanding)
                        WheelAction.MY_POSITION -> camera.resumeFollow()
                        // The app used before comes to the front, Northstar keeps running
                        WheelAction.LEAVE_APP -> activity.moveTaskToBack(true)
                    }
                }
                // A: presses the framed button. Without one: map moved away (crosshair shown) → point menu for the crosshair;
                // A again (menu open or not moved) → back to the position; "Back to track" offered on the map alone → its choice
                RemoteAction.Recenter -> when {
                    point != null && usedFor !== point -> { dialogs.closePoint(map); camera.resumeFollow() }
                    popup || frame.menuShown || frame.area?.framed == true -> worker.press(popup)
                    !camera.follow -> dialogs.openCenter(map)
                    // The map alone: the frame doesn't get to the card "Back to track"
                    frame.area == null && backOffered(tracks) -> dialogs.waysBack = true
                    // A twice in a row: a module's (cameras); the first one has already done its own
                    else -> {
                        camera.resumeFollow()
                        if (twice.press(SystemClock.uptimeMillis())) Modules.onRemotePress(RemotePress.A_TWICE)
                    }
                }
                // Taught keys of other remotes: they mean the map, a frame or a dialog doesn't change that
                RemoteAction.CenterKey -> when {
                    point != null -> { dialogs.closePoint(map); camera.resumeFollow() }
                    popup || frame.menuShown -> Unit
                    !camera.follow && frame.area == null -> dialogs.openCenter(map)
                    else -> camera.resumeFollow()
                }
                RemoteAction.TrackUpKey -> if (!popup && !frame.menuShown) camera.toggleTrackUp(settings.compassWhenStanding)
                // B: closes the popup, goes back in the menu, takes the frame off the dashboard; otherwise track-up ↔ north-up
                RemoteAction.ToggleNorthUp -> when {
                    point != null -> dialogs.closePoint(map)
                    popup -> popupBack(activity)
                    frame.menuShown -> back(activity)
                    frame.dashboard.framed -> worker.hide()
                    else -> camera.toggleTrackUp(settings.compassWhenStanding)
                }
                // B held: a module's (cameras), else waypoint here (riding aid "Waypoint button", Settings › Functions)
                RemoteAction.MarkWaypoint -> if (!Modules.onRemotePress(RemotePress.B_HELD) && settings.markWaypoint) onWaypoint()
                RemoteAction.WaypointKey -> if (settings.markWaypoint) onWaypoint()
                is RemoteAction.MenuMode -> {
                    worker.menuMode = a.on
                    when {
                        !a.on -> worker.hide()
                        popup || frame.area?.framed != true -> worker.step(RemoteButton.DOWN, popup)
                    }
                }
                is RemoteAction.Focus -> { usedFor = point; worker.step(a.button, popup) }
                RemoteAction.Select -> worker.press(popup)
                // Back only closes something open (menu panel, dialog) – never Northstar itself
                RemoteAction.Back -> if (popup) popupBack(activity) else back(activity)
            }
        }
    }
}

/** More than a dashboard has. */
private const val MAX_BUTTONS = 60

/** Moves the frame and presses its button, with the keys the buttons know anyway. */
@Stable
private class FrameKeys(private val activity: Activity, private val frame: RemoteFrame) {
    /** When the frame was last used: the dashboard's countdown starts again. */
    var lastKey by mutableLongStateOf(0L)
        private set
    var menuMode by mutableStateOf(Modules.host.remoteMenuMode)
    /** The wheel's frame is on the buttons over the map alone, where there is no [RemoteFrame.area]. */
    var onMap by mutableStateOf(false)
        private set

    /** The wheel pushed on the map: the frame appears on the buttons of the dashboard, or on those over the map. */
    fun showFrame() {
        if (frame.area == null) onMap = true
        step(RemoteButton.NEXT, popup = false)
    }

    fun hide() { ours = false; onMap = false; frame.hide() }

    /** The frame on the dashboard came from the remote. */
    private var ours = false

    fun touched() { if (frame.dashboard.framed || onMap) hide() else ours = false }

    /** The first arrow key after a touch makes Android frame some button by itself. Nobody asked for it: the key means the map, or the first step. */
    fun dropAndroidsFrame() { if (frame.dashboard.framed && !ours) hide() }

    /** Menu mode on the map alone and no button framed yet, or the framed one is gone ("End"). */
    private fun startsOnMap(popup: Boolean) = menuMode && !popup && frame.area == null && !frame.dashboard.framed

    /** One step; where no button is framed yet, the first step only shows the frame. */
    fun step(button: RemoteButton, popup: Boolean) {
        lastKey = SystemClock.uptimeMillis(); ours = true
        val area = frame.area.takeIf { !popup }
        if (area != null && !area.framed) { leaveTouchMode(frontWindow(activity)); frame.show(); return }
        if (startsOnMap(popup)) { leaveTouchMode(frontWindow(activity)); frame.showOnMap(); return }
        area?.pastEnd = false
        when (button) {
            RemoteButton.UP -> sendKey(activity, KeyEvent.KEYCODE_DPAD_UP)
            RemoteButton.DOWN -> sendKey(activity, KeyEvent.KEYCODE_DPAD_DOWN)
            RemoteButton.LEFT -> sendKey(activity, KeyEvent.KEYCODE_DPAD_LEFT)
            // Button by button (remotes without a joystick): Tab, Shift+Tab
            RemoteButton.NEXT -> sendKey(activity, KeyEvent.KEYCODE_TAB)
            RemoteButton.PREVIOUS -> sendKey(activity, KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
            else -> sendKey(activity, KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        // With one button only there is no way back from the last one: start over
        if (area?.pastEnd == true) when {
            area === frame.dashboard && button == RemoteButton.NEXT -> toEnd(area, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
            area === frame.dashboard && button == RemoteButton.PREVIOUS -> toEnd(area, 0)
            else -> { frame.hide(); frame.show() }
        }
    }

    /**
     * Past the last button of the dashboard: on with the first one, and the other way round. Not with [FrameArea.start]: that one
     * lies in the middle, a wheel turned on and on would never come to the buttons before it.
     */
    private fun toEnd(area: FrameArea, meta: Int) {
        area.pastEnd = false
        repeat(MAX_BUTTONS) { if (!area.pastEnd) sendKey(activity, KeyEvent.KEYCODE_TAB, meta) }
        area.pastEnd = false
    }

    /** The rocker in a list: several rows at once. */
    fun page(button: RemoteButton, popup: Boolean) {
        val framed = popup || frame.area?.framed == true
        repeat(if (framed) PAGE_STEPS else 1) { step(button, popup) }
    }

    /** Presses the framed button; none framed (its page has changed): shows the frame first. */
    fun press(popup: Boolean) {
        lastKey = SystemClock.uptimeMillis()
        if (!popup && frame.area?.framed == false || startsOnMap(popup)) step(RemoteButton.DOWN, popup = false) else sendKey(activity, KeyEvent.KEYCODE_DPAD_CENTER)
    }
}

/** One step back in the main window: a page of the menu, the menu, the second dashboard. */
private fun back(activity: Activity) {
    val back = (activity as ComponentActivity).onBackPressedDispatcher
    if (back.hasEnabledCallbacks()) back.onBackPressed()
}

/** Northstar's window that has the input focus: a dialog or the menu sheet if one is open, else the activity. */
private fun frontWindow(activity: Activity): View =
    runCatching { WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() } }.getOrNull()
        ?: activity.window.decorView

/** Closes the popup in front (or one step back in it, e.g. a sub-page of the menu sheet). */
private fun popupBack(activity: Activity) {
    val front = frontWindow(activity)
    if (!app.northstar.RemoteKeyRouter.backInPopup(front)) sendKey(activity, KeyEvent.KEYCODE_BACK)
}

/** Keys only reach the buttons through a focused view of the window, and by touch no button takes the frame. */
private fun leaveTouchMode(target: View) {
    if (target.isInTouchMode) target.requestFocusFromTouch() else if (!target.hasFocus()) target.requestFocus()
}

/** A key press (down + up) in the front window; leaves touch mode first so buttons can take the focus frame. */
private fun sendKey(activity: Activity, code: Int, meta: Int = 0) {
    val target = frontWindow(activity)
    runCatching {
        leaveTouchMode(target)
        val t = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            target.dispatchKeyEvent(KeyEvent(t, t, action, code, 0, meta, -1, REMOTE_SCAN_CODE))
        }
    }.onFailure { Log.w("Remote", "key $code not delivered", it) }
}
