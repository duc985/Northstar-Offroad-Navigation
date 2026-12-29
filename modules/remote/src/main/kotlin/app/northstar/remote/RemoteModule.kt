package app.northstar.remote

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.northstar.core.remote.RemoteAction
import app.northstar.core.remote.RemoteButton
import app.northstar.core.remote.RemoteInput
import app.northstar.core.remote.RemoteKeyMap
import app.northstar.module.NorthstarModule
import app.northstar.module.ModuleHost
import app.northstar.module.StatusChip
import app.northstar.module.DeviceLink
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SectionTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Broadcast of DMD's cable service for the DMD Remote 2 (see DMD-For-Devs ControllerExample). */
private const val DMD_ACTION = "com.thorkracing.wireddevices.keypress"

/**
 * Module "Handlebar remote": the DMD Remote 2 – over the DMD cable (DMD's broadcast) or Bluetooth (keyboard keys) –
 * zooms and pans the map and moves a frame over the buttons (dashboards, menus, dialogs, menu mode). Button logic: core RemoteInput. Other
 * remotes: the rider teaches their keys (core RemoteKeyMap, RemoteKeysUi), saved in the prefs "remote".
 */
@SuppressLint("StaticFieldLeak") // application context only
object RemoteModule : NorthstarModule() {
    override val id = "remote"
    override val title = "Handlebar remote"
    override val description = "Zoom and move the map, work the menus – DMD Remote 2 or any other, its buttons can be taught"
    override val icon = NorthstarIcons.Remote

    private var host: ModuleHost? = null
    private val input = RemoteInput()
    private val handler = Handler(Looper.getMainLooper())
    private val chip = MutableStateFlow<StatusChip?>(null)
    override val statusChip: StateFlow<StatusChip?> = chip

    private val _device = MutableStateFlow(DeviceLink("Remote", false))
    /** "Remote" in the status line: blue while a Bluetooth keyboard (remote) is connected, or once DMD's cable has sent a key. */
    override val device: StateFlow<DeviceLink?> = _device
    private var cableSeen = false

    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = updateDevice()
        override fun onInputDeviceRemoved(deviceId: Int) = updateDevice()
        override fun onInputDeviceChanged(deviceId: Int) = updateDevice()
    }

    /** An external (Bluetooth/USB) keyboard-type input device: what a handlebar remote is to Android. */
    private fun updateDevice() {
        val external = (InputDevice.getDeviceIds() ?: IntArray(0)).any { id ->
            val d = InputDevice.getDevice(id) ?: return@any false
            d.isExternal && !d.isVirtual && (d.sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD
        }
        _device.value = DeviceLink("Remote", external || cableSeen)
    }

    private val _keys = MutableStateFlow(RemoteKeyMap())
    /** Which key does what. */
    val keys: StateFlow<RemoteKeyMap> = _keys

    private val _learning = MutableStateFlow<RemoteButton?>(null)
    /** The function waiting for its key: the next key pressed is assigned to it. */
    val learning: StateFlow<RemoteButton?> = _learning

    private val _refused = MutableStateFlow<Int?>(null)
    /** The last key that could not be assigned (one of Android itself). */
    val refused: StateFlow<Int?> = _refused

    private val _moved = MutableStateFlow<RemoteKeyMap.Taught?>(null)
    /** The last teaching that took the key from another function (shown on the page, so nothing changes unseen). */
    val moved: StateFlow<RemoteKeyMap.Taught?> = _moved

    fun learn(button: RemoteButton?) { _learning.value = button; if (button != null) { _refused.value = null; _moved.value = null } }
    // The swap note would be stale once a key goes back to its default
    fun forget(button: RemoteButton) { _moved.value = null; save(_keys.value.forget(button)) }
    fun resetKeys() { _moved.value = null; save(RemoteKeyMap()) }

    private fun save(map: RemoteKeyMap) {
        _keys.value = map
        host?.context?.let { prefs(it).edit { putString(PREF_KEYS, map.store()) } }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private const val PREF_KEYS = "keys"

    private val _monitor = MutableStateFlow<List<Pair<Long, String>>>(emptyList())
    /** Key monitor: the last inputs seen (time, text), newest first, with "→ button" when Northstar uses them (module page). */
    val monitor: StateFlow<List<Pair<Long, String>>> = _monitor

    private fun seen(line: String) {
        _monitor.value = (listOf(System.currentTimeMillis() to line) + _monitor.value).take(MONITOR_LINES)
        android.util.Log.i("Remote", line)
    }

    private const val MONITOR_LINES = 20

    private val _testing = MutableStateFlow(false)
    /** The key monitor has the remote for itself: buttons only appear there, nothing moves or is pressed. */
    val testing: StateFlow<Boolean> = _testing
    private val endTest = Runnable { _testing.value = false }

    /** Ends by itself [TEST_MS] after the last input: without touch the rider must never lose the remote. */
    fun test(on: Boolean) {
        handler.removeCallbacks(endTest)
        _testing.value = on
        if (on) handler.postDelayed(endTest, TEST_MS)
    }

    private const val TEST_MS = 15_000L

    override fun onInputSeen(description: String) {
        val code = Regex("^key (\\d+)").find(description)?.groupValues?.get(1)?.toIntOrNull()
        val use = code?.let { _keys.value.button(it) }?.let { " → $it" } ?: if (code != null) " → not used" else ""
        seen("$description$use")
    }

    private val ticker = object : Runnable {
        override fun run() {
            send(input.tick(SystemClock.uptimeMillis()))
            if (input.anyHeld) handler.postDelayed(this, RemoteInput.TICK_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION") // get(): the typed getters need the type, which differs between service versions
        override fun onReceive(context: Context, intent: Intent) {
            // Everything the DMD service sends, for the key monitor (names and values of all extras)
            val extras = intent.extras?.let { b -> b.keySet().sorted().joinToString { k -> "$k=${b.get(k)}" } } ?: "no extras"
            // Codes as Int, Long or text – whatever the service version sends
            fun code(name: String) = intent.extras?.get(name).let { (it as? Number)?.toInt() ?: (it as? String)?.trim()?.toIntOrNull() }
            val press = code("key_press")
            val release = code("key_release")
            val use = press?.let { _keys.value.button(it) }?.let { " → $it" } ?: if (press != null) " → not used" else ""
            seen("cable: $extras$use")
            if (!cableSeen) { cableSeen = true; updateDevice() }
            press?.let { key(it, true, "cable") }
            release?.let { key(it, false, "cable") }
        }
    }

    override fun onEnable(host: ModuleHost) {
        this.host = host
        _keys.value = RemoteKeyMap.parse(prefs(host.context).getString(PREF_KEYS, null))
        // Exported: DMD's own service sends it; no permission is set on its side
        ContextCompat.registerReceiver(host.context, receiver, IntentFilter(DMD_ACTION), ContextCompat.RECEIVER_EXPORTED)
        host.context.getSystemService(InputManager::class.java)?.registerInputDeviceListener(inputListener, handler)
        updateDevice()
    }

    override fun onDisable() {
        host?.context?.let { runCatching { it.unregisterReceiver(receiver) } }
        host?.context?.getSystemService(InputManager::class.java)?.unregisterInputDeviceListener(inputListener)
        cableSeen = false
        handler.removeCallbacks(ticker)
        _learning.value = null
        test(false)
        send(input.leaveMenuMode())
        host = null
    }

    override fun onKey(keyCode: Int, down: Boolean): Boolean = key(keyCode, down, "Bluetooth")

    private fun key(keyCode: Int, down: Boolean, @Suppress("UNUSED_PARAMETER") source: String): Boolean {
        val learn = _learning.value
        if (learn != null) {
            if (!down) return _keys.value.button(keyCode) != null
            if (!RemoteKeyMap.canLearn(keyCode)) { _refused.value = keyCode; return false }
            _learning.value = null
            val taught = _keys.value.teach(keyCode, learn)
            _moved.value = taught.takeIf { it.takenFrom != null }
            save(taught.map)
            return true
        }
        val b: RemoteButton = _keys.value.button(keyCode) ?: return false
        if (_testing.value) { test(true); return true }
        val now = SystemClock.uptimeMillis()
        send(if (down) input.press(b, now) else input.release(b, now))
        handler.removeCallbacks(ticker)
        if (input.anyHeld) handler.postDelayed(ticker, RemoteInput.TICK_MS)
        return true
    }

    private fun send(actions: List<RemoteAction>) {
        for (a in actions) {
            if (a is RemoteAction.MenuMode) chip.value = if (a.on) StatusChip("◉ MENU", Color(0xFF4FC3F7)) else null
            host?.remote(a)
        }
    }

    @Composable
    override fun Page(host: ModuleHost) {
        val lines by monitor.collectAsState()
        // The monitor shows only what was pressed while this page is open
        LaunchedEffect(Unit) { _monitor.value = emptyList() }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KeyList()
            SectionTitle("How it works")
            Hint("On the dashboards, in menus and in dialogs the joystick moves a yellow frame over the buttons, one button per push: let it go back to the middle, then push again. A presses the framed button, B goes back. On the dashboard B or 10 seconds without a push take the frame away. In lists the rocker moves the frame five rows.")
            Hint("On the map alone and in portrait: joystick moves the map – a crosshair appears. A: menu for the crosshair point (navigate there, save as POI); A again: back to your position. Rocker: zoom in/out (hold to keep zooming).")
            Hint("Without a frame: A back to your position, B track-up ↔ north-up. Hold B: waypoint at your position (into “My POIs”). Hold A: menu mode – the frame also moves over the buttons on the map; hold A again to leave.")
            SectionTitle("Key monitor")
            KeyMonitor(lines)
        }
    }
}
