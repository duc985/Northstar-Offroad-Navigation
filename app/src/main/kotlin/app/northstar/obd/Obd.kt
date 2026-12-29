package app.northstar.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import app.northstar.core.obd.Dtc
import app.northstar.core.obd.DtcMonitor
import app.northstar.core.obd.Elm327
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException
import java.util.UUID

enum class ObdLink { OFF, SEARCHING, CONNECTED }

/** What the OBD2 adapter delivers. Values are null until read (or if the bike does not offer them). */
data class ObdState(
    val link: ObdLink = ObdLink.OFF,
    val device: String? = null,
    val rpm: Int? = null,
    val coolantC: Int? = null,
    val volts: Double? = null,
    /** Engine fault codes seen in two queries in a row (core DtcMonitor), e.g. "P0301". */
    val faults: List<String> = emptyList(),
    /** False: this source has no fault codes (WunderLINQ), so "no faults" would not be true. */
    val readsFaults: Boolean = true,
)

/** Clearing the fault memory. */
enum class ClearFaults { IDLE, RUNNING, DONE, FAILED }

/** A paired Bluetooth device as offered in the adapter choice. */
data class ObdDevice(val name: String, val mac: String, val likely: Boolean)

/**
 * OBD2 over classic Bluetooth (ELM327 and clones, SPP). Runs on its own thread while the app is open and OBD2 is on:
 * tries the saved adapter first, then the paired devices with typical adapter names, verifies each with ATZ (the answer
 * must be an ELM327/STN/vLinker banner), then polls rpm (every cycle), coolant and voltage (every few seconds).
 * Fault codes are read only while the engine has been running for a while (core DtcMonitor), never on connecting.
 * Lost connection: a new attempt every few seconds, so it "just works" once the ignition is on.
 * Errors here never touch the navigation.
 */
object ObdHub {
    private val _state = MutableStateFlow(ObdState())
    val state: StateFlow<ObdState> = _state

    private val _clearing = MutableStateFlow(ClearFaults.IDLE)
    val clearing: StateFlow<ClearFaults> = _clearing

    @Volatile private var worker: Worker? = null

    /** Values from another source than the adapter ([WunderLinqData]); ignored while the adapter's loop runs. */
    internal fun external(state: ObdState) { if (worker == null) _state.value = state }

    /** Clears the fault memory (the rider confirmed it); the result shows in [clearing]. */
    fun clearFaults() {
        val w = worker
        if (w == null || _state.value.link != ObdLink.CONNECTED) { _clearing.value = ClearFaults.FAILED; return }
        _clearing.value = ClearFaults.RUNNING
        w.clearWanted = true
    }

    /** The result was seen. */
    fun clearingSeen() { if (_clearing.value != ClearFaults.RUNNING) _clearing.value = ClearFaults.IDLE }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Starts (or restarts with a new adapter) the connection loop. [savedMac] null = search the paired devices. */
    @Synchronized
    fun start(context: Context, savedMac: String?, onFound: (mac: String, name: String) -> Unit) {
        stop()
        worker = Worker(context.applicationContext, savedMac, onFound).also { it.start() }
    }

    @Synchronized
    fun stop() {
        worker?.quit()
        worker = null
        _state.value = ObdState()
        _clearing.value = ClearFaults.IDLE
    }

    /** Paired devices, typical OBD2 adapter names first. Empty without permission or with Bluetooth off. */
    @SuppressLint("MissingPermission")
    fun pairedDevices(context: Context): List<ObdDevice> {
        if (!hasPermission(context)) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
            .map { ObdDevice(it.name ?: it.address, it.address, Elm327.isLikelyAdapterName(it.name)) }
            .sortedWith(compareByDescending<ObdDevice> { it.likely }.thenBy { it.name.lowercase() })
    }

    private class Worker(private val context: Context, private val savedMac: String?, private val onFound: (String, String) -> Unit) : Thread("obd") {
        @Volatile private var running = true
        @Volatile private var socket: BluetoothSocket? = null
        private var single = true
        private val monitor = DtcMonitor()
        @Volatile var clearWanted = false

        fun quit() { running = false; runCatching { socket?.close() }; interrupt() }

        private fun publish(s: ObdState) { if (running) _state.value = s }

        override fun run() {
            while (running) {
                try {
                    publish(ObdState(ObdLink.SEARCHING, faults = monitor.confirmed))
                    for (device in candidates()) {
                        if (!running) break
                        session(device)
                    }
                } catch (e: Exception) {
                    Log.w("Obd", "OBD2 loop", e)
                }
                if (!running) break
                monitor.disconnected()
                if (clearWanted) { clearWanted = false; _clearing.value = ClearFaults.FAILED }
                publish(ObdState(ObdLink.SEARCHING, faults = monitor.confirmed))
                try { Thread.sleep(RETRY_MS) } catch (_: InterruptedException) { }
            }
        }

        @SuppressLint("MissingPermission")
        private fun candidates(): List<BluetoothDevice> {
            if (!hasPermission(context)) return emptyList()
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
            if (!adapter.isEnabled) return emptyList()
            val bonded = runCatching { adapter.bondedDevices.orEmpty().toList() }.getOrDefault(emptyList())
            savedMac?.let { mac -> return listOfNotNull(bonded.firstOrNull { it.address == mac } ?: runCatching { adapter.getRemoteDevice(mac) }.getOrNull()) }
            return bonded.filter { Elm327.isLikelyAdapterName(it.name) }
        }

        /** Connects, verifies and polls one device until the connection breaks. */
        @SuppressLint("MissingPermission")
        private fun session(device: BluetoothDevice) {
            val s = try {
                device.createRfcommSocketToServiceRecord(UUID.fromString(Elm327.SPP_UUID)).also { socket = it; it.connect() }
            } catch (e: IOException) {
                runCatching { socket?.close() }; socket = null
                return
            }
            try {
                val name = device.name ?: device.address
                var banner = command(s, "ATZ", 2_500)
                if (!Elm327.isAdapterBanner(banner)) banner = command(s, "ATI", 2_000)
                if (!Elm327.isAdapterBanner(banner)) { Log.i("Obd", "$name is no OBD2 adapter"); return }
                onFound(device.address, name)
                Elm327.INIT.forEach { command(s, it, 1_500) }
                single = true
                publish(ObdState(ObdLink.CONNECTED, name, faults = monitor.confirmed))
                poll(s, name)
            } catch (e: IOException) {
                Log.i("Obd", "OBD2 connection lost: ${e.message}")
            } finally {
                runCatching { s.close() }
                socket = null
            }
        }

        private fun poll(s: BluetoothSocket, name: String) {
            var cycle = 0
            var misses = 0
            var st = ObdState(ObdLink.CONNECTED, name, faults = monitor.confirmed)
            var can: Boolean? = null
            monitor.disconnected()
            while (running) {
                // The first request after ATSP0 may take seconds (protocol search)
                var answer = command(s, Elm327.rpmRequest(single), if (cycle == 0) 8_000 else 1_500)
                if (single && Elm327.isUnknownCommand(answer)) { single = false; answer = command(s, Elm327.rpmRequest(false), 1_500) }
                val rpm = Elm327.parseRpm(answer)
                if (rpm == null) {
                    misses++
                    // Hanging adapter: a short reset of the echo usually helps before giving up the connection
                    if (misses % 3 == 0) command(s, "ATE0", 1_000)
                } else misses = 0
                st = st.copy(rpm = rpm ?: st.rpm.takeIf { misses < 3 })
                if (cycle % 10 == 0) {
                    st = st.copy(
                        coolantC = Elm327.parseCoolant(command(s, Elm327.coolantRequest(single), 1_500)) ?: st.coolantC,
                        volts = Elm327.parseVoltage(command(s, Elm327.VOLTAGE_REQUEST, 1_500)) ?: st.volts,
                    )
                }
                val now = SystemClock.elapsedRealtime()
                monitor.onRpm(rpm, now)
                if (clearWanted) {
                    clearWanted = false
                    val ok = Dtc.isCleared(command(s, Dtc.CLEAR, 5_000))
                    if (ok) monitor.cleared(now)
                    _clearing.value = if (ok) ClearFaults.DONE else ClearFaults.FAILED
                } else if (monitor.due(now)) {
                    if (can == null) can = Dtc.isCan(command(s, Dtc.PROTOCOL, 1_500))
                    val codes = Dtc.parse(command(s, Dtc.READ, 4_000), can)
                    if (codes?.isNotEmpty() == true) Log.i("Obd", "fault codes: $codes")
                    monitor.onCodes(codes, now)
                }
                st = st.copy(faults = monitor.confirmed)
                publish(st)
                cycle++
                Thread.sleep(POLL_MS)
            }
        }

        /** Sends [cmd] + CR and reads up to the prompt '>' (or until [timeoutMs]). */
        private fun command(s: BluetoothSocket, cmd: String, timeoutMs: Long): String {
            val out = s.outputStream
            val inp = s.inputStream
            while (inp.available() > 0) inp.read() // stale bytes of a late answer
            out.write("$cmd\r".toByteArray(Charsets.US_ASCII)); out.flush()
            val sb = StringBuilder()
            val end = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < end && running) {
                if (inp.available() > 0) {
                    val c = inp.read()
                    if (c < 0) throw IOException("closed")
                    if (c.toChar() == '>') return sb.toString()
                    sb.append(c.toChar())
                } else Thread.sleep(10)
            }
            return sb.toString()
        }
    }

    private const val RETRY_MS = 4_000L
    private const val POLL_MS = 250L
}
