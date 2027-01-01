package app.northstar.cameratest

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.northstar.core.camera.CameraLink
import app.northstar.core.camera.CameraSession
import app.northstar.core.camera.CameraSession.Companion.seconds
import app.northstar.core.camera.CameraState
import app.northstar.core.camera.DemoCamera
import app.northstar.core.camera.Step
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private val main = Handler(Looper.getMainLooper())

class Found(val name: String, val address: String, val rssi: Int, val device: BluetoothDevice)

enum class Phase(val text: String) { WAKING("Waking the camera …"), CONNECTING("Connecting …"), READY("Connected"), RELEASED("Done, camera released for other apps"), SILENT("Connected, but the camera does not answer"), FAILED("Not connected") }

/** One camera with its own thread; what the screen shows is changed on the main thread only. */
class Camera(
    private val context: Context, val name: String, private val device: BluetoothDevice?,
    /** Wake this camera, connect and record at once. */
    private val wake: Known? = null,
    /** What the tester says the camera is doing; only for the report. */
    private val before: String = "",
) {
    var phase by mutableStateOf(if (wake != null) Phase.WAKING else Phase.CONNECTING); private set
    var problem by mutableStateOf<String?>(null); private set
    var state by mutableStateOf(CameraState()); private set
    var busy by mutableStateOf<String?>(null); private set
    var last by mutableStateOf<Step?>(null); private set
    val steps = mutableStateListOf<Step>()
    /** The tester's own look at the camera – the only real proof. */
    var reallyRecorded by mutableStateOf<Boolean?>(null)

    private class Job(val name: String, val run: (CameraSession) -> Unit)
    private val jobs = LinkedBlockingQueue<Job>()
    @Volatile private var running = true
    @Volatile private var session: CameraSession? = null
    private val thread = Thread({ loop() }, "camera $name").apply { isDaemon = true }

    init { thread.start() }

    private fun log(s: String) = Report.add("[$name] $s")
    private fun ui(block: () -> Unit) { main.post(block) }

    private val tapped = System.nanoTime()
    private fun sinceTap() = (System.nanoTime() - tapped) / 1_000_000
    private var idleSince = System.nanoTime()

    private fun step(s: Step) { log("${if (s.ok) "PASS" else "FAIL"} ${s.name}: ${s.detail}"); ui { steps += s } }

    /**
     * Calls and searches at the same time: an awake camera shows itself at once, a sleeping one after its start. One that
     * connects but stays silent is busy with another app; then a new connection is tried every few seconds, because an old
     * one stays silent. Returns the session that got an answer; null = failed and reported.
     */
    private fun reach(k: Known): Pair<BleLink, CameraSession>? {
        val waker = Waker(context, k.name, k.address, ::log)
        log("---- connect or wake, record, release; last connected ${(System.currentTimeMillis() - k.lastConnected) / 60_000} min ago; tester: $before")
        val shared = waker.usedByOtherApp()
        if (shared != null) step(Step("Camera before", true, "already connected to this device"))
        val refused = waker.call()
        step(Step("Wake signal", refused == null, refused ?: "sent"))
        var device = try { shared ?: waker.look(40_000) { running } } finally { waker.quiet() }
        if (device == null) {
            step(Step("Camera visible", false, "not within 40 s"))
            fail("the camera did not answer. Is it out of reach, or is \"Bluetooth Wakeup\" switched off in the camera's settings?")
            return null
        }
        step(Step("Camera visible", true, "${seconds(sinceTap())} after the tap"))
        ui { phase = Phase.CONNECTING }
        for (n in 1..TRIES) {
            if (!running) return null
            val ble = BleLink(context, device ?: return null, ::log)
            val error = ble.open()
            if (error != null) { step(Step("Connected", false, error)); fail(error); return null }
            val s = CameraSession(ble, authId(context), ::log, { st -> ui { state = st } })
            session = s
            if (s.handshake(mayAsk = false)) {
                step(Step("Camera answers", true, "${seconds(sinceTap())} after the tap, connection $n"))
                return ble to s
            }
            step(Step("Camera answers", false, "connected but silent, connection $n, ${seconds(sinceTap())} after the tap"))
            ble.close()
            if (n < TRIES) { Thread.sleep(5_000); device = waker.look(20_000) { running } ?: break }
        }
        if (running) fail("the camera is awake but does not answer. The Insta360 app is probably still using it")
        return null
    }

    private fun loop() {
        try {
            val link: CameraLink
            var greeted: CameraSession? = null
            if (wake != null && wake.address != DEMO) { val r = reach(wake) ?: return; link = r.first; greeted = r.second }
            else if (device == null) link = DemoCamera(needsPermission = true) else {
                val ble = BleLink(context, device, ::log)
                link = ble
                val error = ble.open()
                if (error != null) { fail(error); return }
            }
            try { talk(link, greeted) } finally { (link as? BleLink)?.close() }
        } catch (_: InterruptedException) {
        } catch (e: Exception) {
            log("error\n" + android.util.Log.getStackTraceString(e))
            fail(e.toString())
        }
    }

    private fun fail(why: String) {
        if (!running) return
        log("not connected: $why")
        ui { phase = Phase.FAILED; problem = why; busy = null; state = state.copy(prompt = null) }
    }

    private fun talk(link: CameraLink, greeted: CameraSession?) {
        val s = greeted ?: CameraSession(link, authId(context), ::log, { st -> ui { state = st } })
        session = s
        val ok = greeted != null || s.handshake()
        if (ok) s.queryBattery()
        if (!link.up) { fail("the connection broke while saying hello"); return }
        if (ok && link is BleLink) KnownCameras.save(context, name, link.address)
        if (wake != null) {
            if (ok) jobs.offer(Job("Test") { it.recordOnce(sinceTapMs = ::sinceTap) { step -> ui { steps += step } } })
            else step(Step("Start", false, "connected, but the camera does not answer"))
        }
        idleSince = System.nanoTime()
        ui { phase = if (ok) Phase.READY else Phase.SILENT }
        // Asked for one recording only: afterwards the camera is let go, so that the Insta360 app can use it
        var once = wake != null && ok
        while (running && link.up) {
            s.resume()
            if (!running) break
            val job = jobs.poll(20, TimeUnit.MILLISECONDS)
            if (job != null) {
                ui { busy = job.name }
                log("---- ${job.name}")
                try { job.run(s) } finally { ui { busy = null }; idleSince = System.nanoTime() }
                if (once) {
                    once = false
                    s.pump(1_000)
                    if (!link.up) break
                    if (link is BleLink) KnownCameras.save(context, name, link.address)
                    log("released")
                    ui { phase = Phase.RELEASED }
                    return
                }
            } else {
                s.pump(300)
                if (System.nanoTime() - asked > 3_000_000_000L) { if (ok) s.queryStatus(); asked = System.nanoTime() }
            }
        }
        // How long a connected camera stays awake decides whether waking is needed at all
        if (link is BleLink) KnownCameras.save(context, name, link.address)
        if (running) fail("connection lost, ${(System.nanoTime() - idleSince) / 1_000_000_000} s after the last action")
    }

    private var asked = 0L

    fun start() = job("Start") { s -> s.start().let { r -> ui { last = r } } }
    fun stop() = job("Stop") { s -> s.stop().let { r -> ui { last = r } } }
    fun askPermission() = job("Asking the camera for permission") { s -> val ok = s.authorize(); ui { phase = if (ok) Phase.READY else Phase.SILENT } }
    fun test() {
        steps.clear(); last = null; reallyRecorded = null
        job("Test") { s -> s.runTest { step -> ui { steps += step } } }
    }
    fun cancel() { log("cancel pressed"); session?.cancel() }

    private fun job(name: String, run: (CameraSession) -> Unit) { jobs.offer(Job(name, run)) }

    /** Ends the connection. A test still running is told to stop its recording first. */
    fun close() {
        running = false
        session?.cancel()
        log("closed")
    }

    fun summary(): String = buildString {
        if (wake != null) appendLine("RECORD AND RELEASE TEST (tester: $before)")
        appendLine("$name: ${phase.text}${problem?.let { " ($it)" } ?: ""}")
        appendLine("  battery ${state.battery ?: "?"} %, last file ${state.lastFile ?: "–"}")
        for (s in steps) appendLine("  ${if (s.ok) "PASS" else "FAIL"}  ${s.name}: ${s.detail}")
        appendLine("  tester: video is really on the camera: ${when (reallyRecorded) { true -> "yes"; false -> "NO"; null -> "not answered" }}")
    }

    companion object {
        const val DEMO = "demo"
        /** New connections to a camera that stays silent, about 11 s each. */
        private const val TRIES = 8
        /** A random name for this installation, so that the camera asks only once. */
        private fun authId(context: Context): String {
            val p = context.getSharedPreferences("camera", Context.MODE_PRIVATE)
            return p.getString("id", null) ?: List(12) { Random.nextInt(16).toString(16) }.joinToString("").uppercase().also { p.edit().putString("id", it).apply() }
        }
    }
}

/** The search for cameras and the connected ones. Main thread. */
@SuppressLint("StaticFieldLeak", "MissingPermission") // application context; permission is checked first
object Cameras {
    val found = mutableStateListOf<Found>()
    val cameras = mutableStateListOf<Camera>()
    var scanning by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    /** Everything nearby instead of cameras only, in case one calls itself something unexpected. */
    var showAll by mutableStateOf(false)
    /** What the tester typed for the report. */
    var notes by mutableStateOf("")
    private var callback: ScanCallback? = null

    val permissions: Array<String> get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun allowed(context: Context) = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun looksLikeInsta360(name: String): Boolean = NAMES.any { name.startsWith(it, ignoreCase = true) } || "insta360" in name.lowercase()

    fun scan(context: Context) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        if (scanner == null) { message = "Switch Bluetooth on first."; return }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && context.getSystemService(LocationManager::class.java)?.isLocationEnabled == false) {
            message = "Android 10 and 11 only search for Bluetooth devices with location switched on."; return
        }
        stopScan(context)
        found.clear()
        message = null
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                val name = result.scanRecord?.deviceName ?: runCatching { d.name }.getOrNull() ?: return
                main.post {
                    if (found.none { it.address == d.address } && looksLikeInsta360(name)) Report.add("found $name, ${result.rssi} dBm")
                    found.removeAll { it.address == d.address }
                    found += Found(name, d.address, result.rssi, d)
                }
            }
            override fun onScanFailed(errorCode: Int) { main.post { scanning = false; message = "The search failed (error $errorCode)."; Report.add("scan failed $errorCode") } }
        }
        runCatching { scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb) }
            .onFailure { message = "The search failed: ${it.message}"; return }
        Report.add("searching")
        callback = cb
        scanning = true
        main.postDelayed({ if (callback === cb) { stopScan(context); if (found.none { looksLikeInsta360(it.name) }) message = NOTHING } }, 15_000)
    }

    fun stopScan(context: Context) {
        val cb = callback ?: return
        callback = null
        scanning = false
        runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(cb) }
    }

    fun connect(context: Context, f: Found) {
        stopScan(context) // searching disturbs connecting
        found.remove(f)
        cameras += Camera(context.applicationContext, f.name, f.device)
    }

    /** Reports of earlier wake tests: each one is a new connection. */
    val finished = mutableStateListOf<String>()

    /** Wakes a camera that was connected before and records. Replaces its card. */
    fun wake(context: Context, k: Known, before: String) {
        stopScan(context)
        message = null
        for (c in cameras.filter { it.name == k.name }) remove(c)
        cameras += Camera(context.applicationContext, k.name, null, k, before)
    }

    fun demo(context: Context) { cameras += Camera(context.applicationContext, "Demo camera", null) }

    fun remove(c: Camera) {
        if (c.steps.isNotEmpty()) finished += c.summary()
        c.close()
        cameras.remove(c)
    }

    private val NAMES = listOf("X3", "X4", "X5", "X6", "Ace", "ONE", "GO")
    private const val NOTHING = "No camera found. Is it switched on, and is the Insta360 app closed on all phones nearby?"
}
