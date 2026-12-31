package app.northstar.goprotest

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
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
import android.os.ParcelUuid
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.northstar.core.camera.Step
import app.northstar.core.gopro.DemoGoPro
import app.northstar.core.gopro.GoProLink
import app.northstar.core.gopro.GoProSession
import app.northstar.core.gopro.GoProSession.Companion.seconds
import app.northstar.core.gopro.GoProState
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private val main = Handler(Looper.getMainLooper())

/** A camera nearby or, with [device] = null, the imitated one. */
class Found(val name: String, val address: String, val rssi: Int, val device: BluetoothDevice?, val announced: Boolean = true)

enum class Phase(val text: String, val open: Boolean) {
    CONNECTING("Connecting …", true), PAIRING("Pairing: if Android or the camera asks, confirm", true), GREETING("Connected, waiting for the camera to answer …", true),
    READY("Connected", true), RELEASED("Done, camera released", false), FAILED("Not connected", false),
}

/** One camera with its own thread; what the screen shows is changed on the main thread only. */
class Camera(
    private val context: Context, val name: String, private val address: String, private val device: BluetoothDevice?,
    /** Connect, record 10 seconds and release at once; holds what the tester says the camera was doing before. */
    private val before: String? = null,
) {
    var phase by mutableStateOf(Phase.CONNECTING); private set
    var problem by mutableStateOf<String?>(null); private set
    var state by mutableStateOf(GoProState()); private set
    var busy by mutableStateOf<String?>(null); private set
    var last by mutableStateOf<Step?>(null); private set
    var keepAwake by mutableStateOf(true); private set
    val steps = mutableStateListOf<Step>()
    /** The tester's own look at the camera: the only real proof. */
    var reallyRecorded by mutableStateOf<Boolean?>(null)

    private class Job(val name: String, val run: (GoProSession) -> Unit)
    private val jobs = LinkedBlockingQueue<Job>()
    @Volatile private var running = true
    @Volatile private var session: GoProSession? = null
    private val tapped = System.nanoTime()
    private var idleSince = System.nanoTime()

    init { Thread({ loop() }, "camera $name").apply { isDaemon = true }.start() }

    private fun log(s: String) = Report.add("[$name] $s")
    private fun ui(block: () -> Unit) { main.post(block) }
    private fun sinceTap() = (System.nanoTime() - tapped) / 1_000_000
    private fun step(s: Step) { log("${if (s.ok) "PASS" else "FAIL"} ${s.name}: ${s.detail}"); ui { steps += s } }

    private fun loop() {
        var ble: BleLink? = null
        try {
            if (before != null) log("---- connect, record, release; tester: $before")
            // A camera that is waking up may drop the first connection while it starts
            for (round in 1..ROUNDS) {
                val link: GoProLink = if (device == null) DemoGoPro(startsMs = if (before != null) 2_000 else 0, cardMs = if (before != null) 3_500 else 0, max = true) else {
                    val b = BleLink(context, device, ::log) { on -> ui { if (phase.open) phase = if (on) Phase.PAIRING else Phase.CONNECTING } }
                    ble = b
                    b.open(attempts = 3) { running }?.let { why -> if (before != null) step(Step("Connected", false, why)); fail(why); return }
                    b
                }
                if (before != null) step(Step("Connected", true, "${seconds(sinceTap())} after the tap" + if (round > 1) ", connection $round" else ""))
                ui { phase = Phase.GREETING }
                if (talk(link, last = round == ROUNDS)) return
                log("the connection broke while saying hello, connecting again")
                ble?.close()
                ui { phase = Phase.CONNECTING }
                Thread.sleep(1_000)
            }
        } catch (e: Exception) {
            log("error\n" + android.util.Log.getStackTraceString(e))
            fail(e.toString())
        } finally { ble?.close() }
    }

    private fun fail(why: String) {
        if (!running) return
        log("not connected: $why")
        ui { phase = Phase.FAILED; problem = why; busy = null; state = state.copy(prompt = null) }
    }

    /** False = the connection broke before the camera answered, and it is not the [last] try. */
    private fun talk(link: GoProLink, last: Boolean): Boolean {
        val s = GoProSession(link, ::log, { st -> ui { state = st } })
        session = s
        if (!s.hello()) {
            if (!running) return true
            if (!link.up && !last) return false
            if (before != null) step(Step("Camera answers", false, "${seconds(sinceTap())} after the tap"))
            fail(if (link.up) "the camera is connected but does not answer. Close the GoPro Quik app on all phones, then try again" else "the connection broke while saying hello")
            return true
        }
        if (device != null) KnownCameras.save(context, name, address)
        if (before != null) {
            step(Step("Camera answers", true, "${seconds(sinceTap())} after the tap"))
            ui { phase = Phase.READY; busy = "Recording" }
            s.recordOnce(sinceTapMs = ::sinceTap) { step -> ui { steps += step } }
            if (link.up) s.pump(1_000)
            log("released")
            ui { busy = null; if (phase.open) phase = Phase.RELEASED }
            return true
        }
        ui { phase = Phase.READY }
        idleSince = System.nanoTime()
        var asked = System.nanoTime()
        while (running && link.up) {
            s.resume()
            if (!running) break
            val job = jobs.poll(20, TimeUnit.MILLISECONDS)
            if (job != null) {
                ui { busy = job.name }
                log("---- ${job.name}")
                try { job.run(s) } finally { ui { busy = null }; idleSince = System.nanoTime() }
            } else {
                s.pump(300)
                // Questions could keep the camera awake: none while that is being tested. The running time is not reported by itself for sure
                val ask = s.state.recording == true || !s.registered && s.keepAwake
                if (ask && System.nanoTime() - asked > 3_000_000_000L) { s.readStatus(); asked = System.nanoTime() }
            }
        }
        // How long a camera stays connected decides whether Northstar has to wake it
        if (running) fail("connection lost, ${(System.nanoTime() - idleSince) / 1_000_000_000} s after the last action, \"Keep awake\" was ${if (s.keepAwake) "on" else "off"}")
        return true
    }

    fun start() = job("Start") { s -> s.start().let { r -> log(r.toString()); ui { last = r } } }
    fun stop() = job("Stop") { s -> s.stop().let { r -> log(r.toString()); ui { last = r } } }
    fun test() {
        steps.clear(); last = null; reallyRecorded = null
        job("Test") { s -> s.runTest { step -> ui { steps += step } } }
    }
    fun cancel() { log("cancel pressed"); session?.cancel() }

    fun keepAwake(on: Boolean) { keepAwake = on; log("keep awake: $on"); jobs.offer(Job("Keep awake") { it.keepAwake = on }) }

    /** The camera goes to sleep and is let go; a new connection should wake it. */
    fun sleep() = job("Sleep") { s ->
        val r = s.sleep()
        log(r.toString())
        ui { last = r }
        if (r.ok) { running = false; ui { phase = Phase.RELEASED } }
    }

    private fun job(name: String, run: (GoProSession) -> Unit) { jobs.offer(Job(name, run)) }

    /** Ends the connection. A test still running stops its recording first. */
    fun close() {
        running = false
        session?.cancel()
        log("closed")
    }

    fun summary(): String = buildString {
        if (before != null) appendLine("CONNECT, RECORD AND RELEASE (tester: $before)")
        appendLine("$name: ${phase.text}${problem?.let { " ($it)" } ?: ""}")
        state.info?.let { appendLine("  ${it.model}, model number ${it.modelNumber}, firmware ${it.firmware}") }
        appendLine("  keep awake signal: ${when (state.keepAliveOk) { true -> "accepted"; false -> "REFUSED"; null -> "no answer" }}")
        appendLine("  battery ${state.battery ?: "?"} %${state.warnings.joinToString("") { ", $it" }}")
        last?.let { appendLine("  last button: ${line(it)}") }
        for (s in steps) appendLine("  ${line(s)}")
        appendLine("  tester: video is really on the camera: ${when (reallyRecorded) { true -> "yes"; false -> "NO"; null -> "not answered" }}")
    }

    private companion object { const val ROUNDS = 3 }

    private fun line(s: Step) = "${if (s.ok) "PASS" else "FAIL"}  ${s.name}: ${s.detail}"
}

/** The search for cameras and the connected one. Main thread. */
@SuppressLint("StaticFieldLeak", "MissingPermission") // application context; permission is checked first
object Cameras {
    val found = mutableStateListOf<Found>()
    /** One at a time: this is about the GoPro, not about several. */
    var camera by mutableStateOf<Camera?>(null); private set
    var scanning by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    /** What the tester typed for the report. */
    var notes by mutableStateOf("")
    /** Results of earlier connections. */
    val finished = mutableStateListOf<String>()
    private var callback: ScanCallback? = null

    val permissions: Array<String> get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun allowed(context: Context) = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adapter(context: Context): BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun scan(context: Context) {
        val scanner = adapter(context)?.takeIf { it.isEnabled }?.bluetoothLeScanner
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
                val name = result.scanRecord?.deviceName ?: runCatching { d.name }.getOrNull()
                // By what it announces, not only by name: the name can be changed
                val announced = result.scanRecord?.serviceUuids?.contains(ParcelUuid(BleLink.SERVICE)) == true
                if (!announced && name?.startsWith("GoPro", ignoreCase = true) != true) return
                main.post {
                    val old = found.find { it.address == d.address }
                    if (old == null) Report.add("found ${name ?: "a GoPro without a name"}, ${result.rssi} dBm, announces FEA6: $announced")
                    found.remove(old)
                    found += Found(name ?: old?.name ?: "GoPro", d.address, result.rssi, d, announced || old?.announced == true)
                }
            }
            override fun onScanFailed(errorCode: Int) { main.post { callback = null; scanning = false; message = "The search failed (error $errorCode)."; Report.add("scan failed $errorCode") } }
        }
        runCatching { scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb) }
            .onFailure { message = "The search failed: ${it.message}"; return }
        Report.add("searching")
        callback = cb
        scanning = true
        main.postDelayed({ if (callback === cb) { stopScan(context); if (found.isEmpty()) { message = NOTHING; Report.add("nothing found") } } }, 15_000)
    }

    fun stopScan(context: Context) {
        val cb = callback ?: return
        callback = null
        scanning = false
        runCatching { adapter(context)?.bluetoothLeScanner?.stopScan(cb) }
    }

    /** One that calls itself GoPro but doesn't announce the service is only shown when there is nothing better. */
    val choice: List<Found> get() = found.filter { it.announced }.ifEmpty { found }.sortedByDescending { it.rssi }

    fun connect(context: Context, f: Found) = open(context, f, null)

    /** Cameras this device is paired with; they need no search. */
    fun known(context: Context): List<Found> {
        val adapter = adapter(context)
        val paired = if (!allowed(context)) emptyList() else runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet()).toList()
        val saved = KnownCameras.all(context)
        return paired.mapNotNull { d ->
            val name = saved[d.address] ?: d.name?.takeIf { it.startsWith("GoPro", ignoreCase = true) } ?: return@mapNotNull null
            Found(name, d.address, 0, d)
        } + if (BuildConfig.DEBUG) listOf(demo) else emptyList()
    }

    /** Connects to a known camera, asleep or not, records 10 seconds and lets it go. */
    fun recordOnce(context: Context, f: Found, before: String) = open(context, f, before)

    private fun open(context: Context, f: Found, before: String?) {
        if (f.device != null && adapter(context)?.isEnabled != true) { message = "Switch Bluetooth on first."; return }
        stopScan(context) // searching disturbs connecting
        message = null
        found.clear()
        remove()
        camera = Camera(context.applicationContext, f.name, f.address, f.device, before)
    }

    fun remove() {
        val c = camera ?: return
        finished += c.summary()
        c.close()
        camera = null
    }

    val demo = Found("Demo GoPro", "demo", 0, null)
    private const val NOTHING = "No GoPro found. Is it switched on and in pairing mode, and is the GoPro Quik app closed on all phones nearby?"
}

/** Names of the cameras that answered once, by Bluetooth address. */
object KnownCameras {
    private fun prefs(context: Context) = context.getSharedPreferences("gopro", Context.MODE_PRIVATE)
    fun all(context: Context): Map<String, String> = prefs(context).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
    fun save(context: Context, name: String, address: String) { prefs(context).edit().putString(address, name).apply() }
    fun clear(context: Context) { prefs(context).edit().clear().apply() }
}
