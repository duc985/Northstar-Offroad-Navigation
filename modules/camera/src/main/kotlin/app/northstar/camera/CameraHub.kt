package app.northstar.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import app.northstar.core.camera.CameraButton
import app.northstar.core.camera.CameraKeeper
import app.northstar.core.camera.CameraKeeper.Command
import app.northstar.core.camera.CameraMaker
import app.northstar.core.camera.CameraNews
import app.northstar.core.camera.CameraPhase
import app.northstar.core.camera.CameraRadio
import app.northstar.core.camera.CameraView
import app.northstar.core.camera.DemoCamera
import app.northstar.core.camera.DemoRadio
import app.northstar.core.camera.PairedCamera
import app.northstar.core.camera.RemotePlan
import app.northstar.core.camera.RidingGate
import app.northstar.core.gopro.DemoGoProRadio
import app.northstar.module.MapNote
import app.northstar.module.settingsPrefs
import app.northstar.ui.NorthstarColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlin.random.Random

/**
 * The paired cameras, their settings and one [CameraKeeper] with its own thread for each. Everything here runs on the main
 * thread and never waits for a camera; only [onView] comes from the cameras' threads.
 */
@SuppressLint("StaticFieldLeak") // application context
internal object CameraHub {
    private class Running(val keeper: CameraKeeper, val thread: Thread)

    private val main = Handler(Looper.getMainLooper())
    private var context: Context? = null
    private val running = HashMap<String, Running>()

    private val _cameras = MutableStateFlow<List<PairedCamera>>(emptyList())
    val cameras: StateFlow<List<PairedCamera>> = _cameras
    private val _views = MutableStateFlow<Map<String, CameraView>>(emptyMap())
    /** What is known about each camera, by address. */
    val views: StateFlow<Map<String, CameraView>> = _views
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())
    /** Cameras without a tile on the map for now: they were not there when the rider wanted to start them ([CameraView.away]). */
    val hidden: StateFlow<Set<String>> = _hidden
    private val hiding = HashMap<String, Runnable>()
    private val _note = MutableStateFlow<MapNote?>(null)
    val note: StateFlow<MapNote?> = _note

    val onMap = MutableStateFlow(true)
    val keepReady = MutableStateFlow(false)
    val button = MutableStateFlow(CameraButton.A_TWICE)

    private var gate = RidingGate()

    // ---- life ----

    fun start(c: Context) {
        context = c
        gate = RidingGate()
        val p = settings(c)
        onMap.value = p.getBoolean("onMap", true)
        keepReady.value = p.getBoolean("keepReady", false)
        button.value = CameraButton.of(p.getString("button", null))
        _cameras.value = PairedCamera.parse(p.getString("cameras", null))
        val before = state(c).getStringSet("recording", null).orEmpty()
        for (cam in _cameras.value) attend(cam, cam.address in before)
    }

    fun stop() {
        main.removeCallbacks(checkRiding)
        clearNote()
        for (r in running.values) r.keeper.close()
        running.clear()
        _views.value = emptyMap()
        for (h in hiding.values) main.removeCallbacks(h)
        hiding.clear(); _hidden.value = emptySet()
        context = null
    }

    private fun attend(cam: PairedCamera, recordingBefore: Boolean = false) {
        val c = context ?: return
        val log = { s: String -> Log.i(TAG, "${cam.label}: $s"); Unit }
        val radio: CameraRadio = demos[cam.address]?.invoke() ?: when (cam.maker) {
            CameraMaker.INSTA360 -> BleRadio(c, cam.name, cam.address, log)
            CameraMaker.GOPRO -> GoProRadio(c, cam.name, cam.address, log)
        }
        val keeper = CameraKeeper(radio, authId(c), recordingBefore, log, clock = SystemClock::elapsedRealtime) { v -> onView(cam.address, v) }
        val first = CameraView(if (recordingBefore) CameraPhase.UNKNOWN else CameraPhase.READY, battery = cam.battery)
        _views.update { it + (cam.address to first) }
        keeper.keep = keepNow()
        val thread = Thread(keeper::run, "camera ${cam.label}").apply { isDaemon = true }
        running[cam.address] = Running(keeper, thread)
        thread.start()
    }

    /** From the camera's thread. */
    private fun onView(address: String, v: CameraView) {
        main.post {
            // Let go meanwhile (removed, module switched off)
            if (running[address]?.keeper?.view == null) return@post
            val old = _views.value[address]
            _views.update { it + (address to v.copy(battery = v.battery ?: old?.battery)) }
            if (v.battery != null && v.battery != old?.battery) change(address) { it.copy(battery = v.battery) }
            if (old?.phase?.recording != v.phase.recording) saveRecording()
            if (!v.away) showTile(address) else if (old?.away != true) hideTile(address)
            report(address)
        }
    }

    /** "not reachable" stays for a moment first, so that the rider sees why the tile goes. */
    private fun hideTile(address: String) {
        val h = Runnable { hiding.remove(address); _hidden.update { it + address } }
        hiding.put(address, h)?.let(main::removeCallbacks)
        main.postDelayed(h, SHOW_AWAY_MS)
    }

    /** The tile is back at once, or stays. */
    fun showTile(address: String) {
        hiding.remove(address)?.let(main::removeCallbacks)
        _hidden.update { it - address }
    }

    // ---- settings ----

    private fun settings(c: Context): SharedPreferences = c.settingsPrefs("camera")

    /** What belongs to this device and this moment: not in the settings file. */
    private fun state(c: Context): SharedPreferences = c.getSharedPreferences("cameraState", Context.MODE_PRIVATE)

    fun setOnMap(on: Boolean) { onMap.value = on; save { putBoolean("onMap", on) } }
    fun setKeepReady(on: Boolean) { keepReady.value = on; save { putBoolean("keepReady", on) }; applyKeep() }
    fun setButton(b: CameraButton) { button.value = b; save { putString("button", b.name) } }
    fun rename(address: String, label: String) = change(address) { it.copy(label = label.trim().take(PairedCamera.MAX_LABEL).ifEmpty { it.label }) }
    fun setWithRemote(address: String, on: Boolean) = change(address) { it.copy(withRemote = on) }

    fun add(name: String, address: String, maker: CameraMaker) {
        if (_cameras.value.size >= PairedCamera.MAX || _cameras.value.any { it.address == address }) return
        val label = PairedCamera.labelFor(name)
        // Two of the same kind: tell them apart
        val used = _cameras.value.map { it.label }
        val own = if (label !in used) label else (2..PairedCamera.MAX).map { "$label ($it)" }.first { it !in used }
        val cam = PairedCamera(name, address, own, maker = maker)
        saveCameras(_cameras.value + cam)
        attend(cam)
        running[address]?.keeper?.send(Command.GREET)
    }

    fun remove(address: String) {
        running.remove(address)?.keeper?.close()
        _views.update { it - address }
        showTile(address)
        saveCameras(_cameras.value.filter { it.address != address })
        saveRecording()
    }

    private fun change(address: String, how: (PairedCamera) -> PairedCamera) =
        saveCameras(_cameras.value.map { if (it.address == address) how(it) else it })

    private fun saveCameras(list: List<PairedCamera>) { _cameras.value = list; save { putString("cameras", PairedCamera.store(list)) } }
    private fun save(what: SharedPreferences.Editor.() -> Unit) { context?.let { settings(it).edit { what() } } }
    private fun saveRecording() {
        val now = _views.value.filterValues { it.phase.recording }.keys
        context?.let { state(it).edit { putStringSet("recording", now) } }
    }

    /** A random name for this installation, so that a camera asks only once. */
    private fun authId(c: Context): String {
        val p = state(c)
        return p.getString("id", null) ?: List(12) { Random.nextInt(16).toString(16) }.joinToString("").uppercase().also { p.edit { putString("id", it) } }
    }

    // ---- keep ready ----

    private val checkRiding = Runnable { applyKeep() }

    fun onSpeed(speedMps: Double?) {
        if (!keepReady.value) return
        val now = SystemClock.elapsedRealtime()
        val before = gate.riding(now)
        if (gate.onSpeed(speedMps ?: 0.0, now) != before) applyKeep()
    }

    private fun keepNow() = keepReady.value && gate.riding(SystemClock.elapsedRealtime())

    private fun applyKeep() {
        val keep = keepNow()
        for (r in running.values) r.keeper.keep = keep
        // Without GPS (screen off, no track) nothing else would end it
        main.removeCallbacks(checkRiding)
        if (keep) main.postDelayed(checkRiding, 30_000)
    }

    // ---- start and stop ----

    /** Tile tapped. */
    fun tap(address: String) {
        val phase = _views.value[address]?.phase ?: return
        val c = when (phase) {
            CameraPhase.READY, CameraPhase.UNREACHABLE, CameraPhase.SILENT, CameraPhase.NOT_STARTED -> Command.START
            CameraPhase.WAKING, CameraPhase.STARTING, CameraPhase.RECORDING -> Command.STOP
            CameraPhase.UNKNOWN -> Command.CHECK
            CameraPhase.STOPPING, CameraPhase.LOOKING -> return
        }
        asked = Asked(if (c == Command.STOP) RemotePlan.STOP else RemotePlan.START, mapOf(address to phase), onlyProblems = true)
        running[address]?.keeper?.send(c)
    }

    /** Button of the remote: all cameras chosen for it. */
    fun remote() {
        val chosen = _cameras.value.filter { it.withRemote }
        val phases = chosen.associate { it.address to (_views.value[it.address]?.phase ?: CameraPhase.READY) }
        when (val plan = RemotePlan.of(phases.values.toList())) {
            RemotePlan.NOTHING -> tell("No camera starts with the remote", NorthstarColors.Warn)
            RemotePlan.WAIT -> tell("Waking the camera …", NorthstarColors.Warn)
            RemotePlan.START -> {
                tell(if (phases.size == 1) "Starting the camera …" else "Starting ${phases.size} cameras …", NorthstarColors.Warn)
                asked = Asked(plan, phases)
                for (a in phases.keys) running[a]?.keeper?.send(Command.START)
            }
            RemotePlan.STOP -> {
                val on = phases.filterValues { it.recording || it.onTheWay }
                asked = Asked(plan, on)
                for (a in on.keys) running[a]?.keeper?.send(Command.STOP)
            }
        }
    }

    // ---- messages ----

    /** What the rider asked for, until it is reported: the cameras with their state at that moment. */
    private class Asked(val plan: RemotePlan, val before: Map<String, CameraPhase>, val onlyProblems: Boolean = false) { val moved = HashSet<String>() }

    private var asked: Asked? = null

    private fun report(address: String) {
        val a = asked ?: return
        val views = _views.value
        // What was there before the press is no answer to it (e.g. "not reachable" from the last time)
        if (address in a.before && views[address]?.phase != a.before[address]) a.moved += address
        if (!a.moved.containsAll(a.before.keys)) return
        val now = a.before.keys.map { k -> (_cameras.value.firstOrNull { it.address == k }?.label ?: "Camera") to (views[k]?.phase ?: CameraPhase.READY) }
        val news = CameraNews.of(a.plan, now) ?: return
        val bad = now.any { it.second.problem || it.second == CameraPhase.UNKNOWN }
        asked = null
        if (bad || !a.onlyProblems) tell(news, if (bad) NorthstarColors.Warn else RecordRed, if (bad) 6_000 else 3_000)
    }

    private val hideNote = Runnable { _note.value = null }

    private fun tell(text: String, color: Color, ms: Long = 3_000) {
        main.removeCallbacks(hideNote)
        _note.value = MapNote(text, color)
        main.postDelayed(hideNote, ms)
    }

    private fun clearNote() { asked = null; main.removeCallbacks(hideNote); _note.value = null }

    // ---- permissions, demo ----

    val permissions: Array<String> get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun allowed(c: Context) = permissions.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Imitated cameras for the debug build: one that sleeps first, one that never answers, one that is not there, a GoPro. */
    val DEMOS = listOf(
        FoundCamera("Demo Cam ABC123", "00:00:00:00:00:01", CameraMaker.INSTA360), FoundCamera("Silent Cam ABC124", "00:00:00:00:00:02", CameraMaker.INSTA360),
        FoundCamera("Far Cam ABC125", "00:00:00:00:00:03", CameraMaker.INSTA360), FoundCamera("Demo GoPro 0000", "00:00:00:00:00:04", CameraMaker.GOPRO),
    )
    private val demos: Map<String, () -> CameraRadio> = mapOf(
        DEMOS[0].address to { DemoRadio() },
        DEMOS[1].address to { DemoRadio(DemoCamera(needsPermission = true, confirms = false), awake = true) },
        DEMOS[2].address to { DemoRadio(inReach = false) },
        DEMOS[3].address to { DemoGoProRadio() },
    )

    private const val SHOW_AWAY_MS = 10_000L
    private const val TAG = "Camera"
}
