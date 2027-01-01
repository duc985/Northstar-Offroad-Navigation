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
import app.northstar.core.obd.DtcMonitor
import app.northstar.core.obd.Elm327
import app.northstar.core.obd.ObdClock
import app.northstar.core.obd.ObdReader
import app.northstar.core.obd.ObdValues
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
    /** False: the fault memory was not read yet (the engine has to run for two minutes first), so nothing is known about faults. */
    val faultsChecked: Boolean = false,
)

/** Clearing the fault memory. */
enum class ClearFaults { IDLE, RUNNING, DONE, FAILED }

/** A paired Bluetooth device as offered in the adapter choice. */
data class ObdDevice(val name: String, val mac: String, val likely: Boolean)

/**
 * OBD2 over classic Bluetooth (ELM327 and clones, SPP). Runs on its own thread while the app is open and OBD2 is on:
 * tries the saved adapter first, then the paired devices with typical adapter names, verifies each with ATZ (the answer
 * must be an ELM327/STN/vLinker banner), then polls rpm (every cycle), coolant and voltage (every few seconds): core ObdReader.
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
        private val monitor = DtcMonitor()
        @Volatile var clearWanted = false

        fun quit() { running = false; runCatching { socket?.close() }; interrupt() }

        private fun publish(s: ObdState) { if (running) _state.value = s }

        override fun run() {
            while (running) {
                try {
                    publish(searching())
                    for (device in candidates()) {
                        if (!running) break
                        session(device)
                    }
                } catch (e: Exception) {
                    Log.w("Obd", "OBD2 loop", e)
                }
                if (!running) break
                monitor.disconnected()
                // Also when the connection broke in the middle of it
                if (_clearing.value == ClearFaults.RUNNING) { clearWanted = false; _clearing.value = ClearFaults.FAILED }
                publish(searching())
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

        /** Connects, verifies and polls one device until the connection breaks or the adapter falls silent. */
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
                val reader = ObdReader(s.inputStream, s.outputStream, monitor, SystemTime) { running }
                if (!reader.open()) { Log.i("Obd", "$name is no OBD2 adapter"); return }
                onFound(device.address, name)
                publish(shown(name, ObdValues()))
                reader.poll(
                    clearWanted = { if (clearWanted) { clearWanted = false; true } else false },
                    onCleared = { _clearing.value = if (it) ClearFaults.DONE else ClearFaults.FAILED },
                    onFaults = { Log.i("Obd", "fault codes: $it") },
                ) { publish(shown(name, it)) }
            } catch (e: IOException) {
                Log.i("Obd", "OBD2 connection lost: ${e.message}")
            } finally {
                runCatching { s.close() }
                socket = null
            }
        }

        private fun shown(name: String, v: ObdValues) =
            ObdState(ObdLink.CONNECTED, name, v.rpm, v.coolantC, v.volts, monitor.confirmed, faultsChecked = monitor.checked)

        private fun searching() = ObdState(ObdLink.SEARCHING, faults = monitor.confirmed, faultsChecked = monitor.checked)
    }

    private object SystemTime : ObdClock {
        override fun now() = SystemClock.elapsedRealtime()
        override fun sleep(ms: Long) = Thread.sleep(ms)
    }

    private const val RETRY_MS = 4_000L
}
