package app.northstar

import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inspector.WindowInspector
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.compose.ui.window.DialogWindowProvider
import app.northstar.core.remote.StickKeys
import app.northstar.core.remote.SwallowedPress
import app.northstar.modules.Modules
import app.northstar.screen.REMOTE_SCAN_CODE

/**
 * Hands the keys of a Bluetooth remote to the modules first – in the activity's window and in every popup (dialogs,
 * the menu sheet), which are windows of their own: Android gives a popup's keys to the popup only, so without this
 * a remote's keys did nothing there or the popup used them as its own arrow/Enter/Esc keys (the cable remote's
 * broadcast reached the module all along).
 */
internal object RemoteKeyRouter {
    // A remote whose joystick is a gamepad hat/stick (positions, not arrow keys): turned into arrow keys
    private val stick = StickKeys()
    private val swallowed = SwallowedPress()

    /** Northstar's window came to the front. */
    fun inFront() = swallowed.inFront(SystemClock.uptimeMillis())

    /** True = a module used the key. Not the keys Northstar sends itself in the remote's menu mode. */
    @Suppress("DEPRECATION") // ACTION_MULTIPLE is only sorted out
    fun key(event: KeyEvent): Boolean {
        if (event.scanCode == REMOTE_SCAN_CODE || event.action == KeyEvent.ACTION_MULTIPLE) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        if (down) swallowed.onDown(event.keyCode)
        val late = !down && swallowed.onUp(event.keyCode, event.downTime)
        if (down && event.repeatCount == 0 || late) {
            Modules.onInputSeen("key ${event.keyCode} ${KeyEvent.keyCodeToString(event.keyCode)} · scan ${event.scanCode} · ${event.device?.name ?: "?"}")
        }
        if (late) Modules.onKey(event.keyCode, true)
        return Modules.onKey(event.keyCode, down)
    }

    fun motion(ev: MotionEvent): Boolean {
        if (!ev.isFromSource(InputDevice.SOURCE_JOYSTICK) || ev.action != MotionEvent.ACTION_MOVE) return false
        var x = ev.getAxisValue(MotionEvent.AXIS_HAT_X); var y = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (x == 0f && y == 0f) { x = ev.getAxisValue(MotionEvent.AXIS_X); y = ev.getAxisValue(MotionEvent.AXIS_Y) }
        val keys = stick.update(x, y)
        if (keys.isEmpty()) return false
        Modules.onInputSeen("joystick x=%.1f y=%.1f · %s".format(x, y, ev.device?.name ?: "?"))
        var handled = false
        for ((code, down) in keys) handled = Modules.onKey(code, down) || handled
        return handled
    }

    /**
     * Routes the keys of the popups open now through [key]. Called when a window of Northstar loses the focus –
     * that is when a popup opens; popups opened from a popup are found through that popup's own focus listener.
     */
    fun attachToPopups() {
        val views = runCatching { WindowInspector.getGlobalWindowViews() }.getOrNull() ?: return
        for (root in views) {
            val window = findDialogWindow(root) ?: continue
            val callback = window.callback ?: continue
            if (callback is Routed) continue
            window.callback = Routed(callback)
            root.viewTreeObserver.addOnWindowFocusChangeListener { focused -> if (!focused) root.post(::attachToPopups) }
            Log.d("Remote", "keys of popup ${root.javaClass.simpleName} routed")
        }
    }

    /**
     * "Back" for the popup whose window view is [root]: an injected Back key does nothing there with predictive back
     * (Android 13+ hands Back to the window's back dispatcher, not to the key handling), so the dialog's own back
     * dispatcher is called. False = not a popup Northstar knows.
     */
    fun backInPopup(root: View): Boolean {
        val callback = findDialogWindow(root)?.callback
        val owner = ((callback as? Routed)?.inner ?: callback) as? OnBackPressedDispatcherOwner ?: return false
        owner.onBackPressedDispatcher.onBackPressed()
        return true
    }

    /** The window of a Compose popup (Dialog, AlertDialog, ModalBottomSheet): its content view knows it. */
    private fun findDialogWindow(view: View, depth: Int = 0): Window? {
        if (view is DialogWindowProvider) return view.window
        if (view !is ViewGroup || depth > 4) return null
        for (i in 0 until view.childCount) findDialogWindow(view.getChildAt(i), depth + 1)?.let { return it }
        return null
    }

    /** A popup's window callback with the remote's keys going to the modules first. */
    private class Routed(val inner: Window.Callback) : Window.Callback by inner {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean = runCatching { key(event) }.getOrDefault(false) || inner.dispatchKeyEvent(event)

        override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
            runCatching { motion(event) }.getOrDefault(false) || inner.dispatchGenericMotionEvent(event)
    }
}
