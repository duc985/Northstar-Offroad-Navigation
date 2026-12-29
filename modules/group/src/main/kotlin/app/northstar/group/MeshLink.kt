package app.northstar.group

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import app.northstar.core.mesh.MeshProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private const val TAG = "MeshLink"

enum class LinkStatus { OFF, NO_NODE, NO_PERMISSION, BLUETOOTH_OFF, CONNECTING, PAIRING, CONNECTED }

data class LinkState(val status: LinkStatus = LinkStatus.OFF, val device: String? = null)

/** A Meshtastic node found by the Bluetooth search. */
data class FoundNode(val name: String, val mac: String, val rssi: Int)

/**
 * The Bluetooth LE link to the own Meshtastic node (phone API of firmware 2.x): connect, ask for the node list, then read
 * every FromRadio frame the node announces and hand it to [onFrame]; frames to send go to ToRadio. Runs on its own
 * thread while the module is on. Lost connection: a new attempt every few seconds, so it "just works" once the node
 * is switched on. Errors here never touch the navigation.
 */
object MeshLink {
    private val _state = MutableStateFlow(LinkState())
    val state: StateFlow<LinkState> = _state

    // Holds only the application context – no leak
    @SuppressLint("StaticFieldLeak")
    @Volatile private var worker: Worker? = null

    fun hasPermission(context: Context): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        granted(context, Manifest.permission.BLUETOOTH_CONNECT) && granted(context, Manifest.permission.BLUETOOTH_SCAN)
    } else granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    /** The permissions to ask for (Android 12+), empty below. */
    val permissions: Array<String> get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN) else emptyArray()

    private fun granted(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** Starts (or restarts with another node) the connection loop; [mac] null = no node chosen yet. */
    @Synchronized
    fun start(context: Context, mac: String?, onFrame: (ByteArray) -> Unit) {
        stop()
        if (mac == null) { _state.value = LinkState(LinkStatus.NO_NODE); return }
        worker = Worker(context.applicationContext, mac, onFrame).also { it.start() }
    }

    @Synchronized
    fun stop() {
        worker?.quit()
        worker = null
        _state.value = LinkState()
    }

    /** Queues a ToRadio frame; false without a connection (nothing is kept for later). */
    fun send(frame: ByteArray): Boolean {
        val w = worker ?: return false
        if (_state.value.status != LinkStatus.CONNECTED) return false
        w.enqueue(frame)
        return true
    }

    // ---- search ----

    private val _found = MutableStateFlow<List<FoundNode>>(emptyList())
    val found: StateFlow<List<FoundNode>> = _found
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning
    @Volatile private var scanCallback: ScanCallback? = null

    /** Looks for Meshtastic nodes nearby for [seconds]; results in [found]. False if Bluetooth or the permission is missing. */
    @SuppressLint("MissingPermission")
    fun scan(context: Context, seconds: Int = 12): Boolean {
        if (!hasPermission(context)) return false
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        if (!adapter.isEnabled) return false
        val scanner = adapter.bluetoothLeScanner ?: return false
        stopScan(context)
        _found.value = emptyList()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                val name = runCatching { d.name }.getOrNull() ?: result.scanRecord?.deviceName ?: d.address
                val node = FoundNode(name, d.address, result.rssi)
                _found.value = (_found.value.filter { it.mac != node.mac } + node).sortedByDescending { it.rssi }
            }
            override fun onScanFailed(errorCode: Int) { Log.w(TAG, "scan failed: $errorCode"); _scanning.value = false }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(UUID.fromString(MeshProtocol.SERVICE_UUID))).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        return runCatching {
            scanner.startScan(listOf(filter), settings, cb)
            scanCallback = cb
            _scanning.value = true
            Thread {
                try { Thread.sleep(seconds * 1000L) } catch (_: InterruptedException) { }
                if (scanCallback === cb) stopScan(context)
            }.apply { isDaemon = true }.start()
            true
        }.getOrElse { Log.w(TAG, "scan", it); false }
    }

    @SuppressLint("MissingPermission")
    fun stopScan(context: Context) {
        val cb = scanCallback ?: return
        scanCallback = null
        _scanning.value = false
        runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(cb) }
    }

    // ---- connection ----

    private sealed interface GattResult {
        data class Connection(val connected: Boolean) : GattResult
        data class Done(val what: String, val status: Int, val value: ByteArray? = null) : GattResult
    }

    @SuppressLint("MissingPermission")
    private class Worker(private val context: Context, private val mac: String, private val onFrame: (ByteArray) -> Unit) : Thread("mesh") {
        @Volatile private var running = true
        @Volatile private var gatt: BluetoothGatt? = null
        @Volatile private var connected = false
        private val results = LinkedBlockingQueue<GattResult>()
        private val outgoing = LinkedBlockingQueue<ByteArray>(32)
        /** Released when the node announces frames, a frame is queued or the link breaks. */
        private val wake = Semaphore(0)

        fun quit() { running = false; wake.release(); interrupt() }

        fun enqueue(frame: ByteArray) { if (outgoing.offer(frame)) wake.release() }

        private fun publish(s: LinkState) { if (running) _state.value = s }

        override fun run() {
            while (running) {
                try {
                    session()
                } catch (_: InterruptedException) {
                } catch (e: Exception) {
                    Log.w(TAG, "mesh link", e)
                }
                close()
                if (!running) break
                try { sleep(RETRY_MS) } catch (_: InterruptedException) { }
            }
        }

        private fun close() {
            runCatching { gatt?.disconnect() }
            runCatching { gatt?.close() }
            gatt = null
            connected = false
        }

        private val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                val up = newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS
                if (!up) connected = false
                results.offer(GattResult.Connection(up))
                wake.release()
            }
            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { results.offer(GattResult.Done("mtu", status)) }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { results.offer(GattResult.Done("services", status)) }
            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { results.offer(GattResult.Done("descriptor", status)) }
            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { results.offer(GattResult.Done("write", status)) }

            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                results.offer(GattResult.Done("read", status, value))
            }
            @Deprecated("Android 12 and older")
            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) results.offer(GattResult.Done("read", status, c.value))
            }
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { wake.release() }
            @Deprecated("Android 12 and older")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) wake.release()
            }
        }

        private fun session() {
            if (!hasPermission(context)) { publish(LinkState(LinkStatus.NO_PERMISSION)); return }
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null || !adapter.isEnabled) { publish(LinkState(LinkStatus.BLUETOOTH_OFF)); return }
            val device = adapter.getRemoteDevice(mac)
            val name = runCatching { device.name }.getOrNull() ?: mac
            publish(LinkState(LinkStatus.CONNECTING, name))
            results.clear()
            @Suppress("DEPRECATION") // its replacement needs Android 17
            val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return
            gatt = g
            val c = await<GattResult.Connection>(CONNECT_MS) ?: return
            if (!c.connected) return
            connected = true
            g.requestMtu(512)
            await<GattResult.Done>(5_000) // a smaller MTU only means more reads
            if (!g.discoverServices() || await<GattResult.Done>(15_000)?.status != BluetoothGatt.GATT_SUCCESS) return
            val service = g.getService(UUID.fromString(MeshProtocol.SERVICE_UUID)) ?: run { Log.i(TAG, "$name has no Meshtastic service"); return }
            val toRadio = service.getCharacteristic(UUID.fromString(MeshProtocol.TO_RADIO_UUID)) ?: return
            val fromRadio = service.getCharacteristic(UUID.fromString(MeshProtocol.FROM_RADIO_UUID))
                ?: service.getCharacteristic(UUID.fromString(MeshProtocol.FROM_RADIO_OLD_UUID)) ?: return
            val fromNum = service.getCharacteristic(UUID.fromString(MeshProtocol.FROM_NUM_UUID)) ?: return

            // The first read may need pairing (PIN on the node's screen): Android asks, we wait
            if (!readWithPairing(g, fromRadio, device, name)) return
            subscribe(g, fromNum)
            publish(LinkState(LinkStatus.CONNECTED, name))
            write(g, toRadio, MeshProtocol.wantConfig(Random.nextInt(1, Int.MAX_VALUE)))
            drain(g, fromRadio)
            while (running && connected) {
                wake.tryAcquire(POLL_MS, TimeUnit.MILLISECONDS)
                wake.drainPermits()
                while (true) { val f = outgoing.poll() ?: break; if (!write(g, toRadio, f)) Log.w(TAG, "send failed") }
                if (!drain(g, fromRadio)) break
            }
            Log.i(TAG, "connection to $name ended")
        }

        /**
         * First read of FromRadio. The node's characteristics are encrypted (PIN pairing): Android either answers with an
         * authentication error or starts the pairing by itself and holds the read until the PIN is entered – then the
         * read times out here while the PIN dialog is still open. Both cases wait for the pairing (up to a minute)
         * instead of dropping the link, which would break the pairing off.
         */
        private fun readWithPairing(g: BluetoothGatt, fromRadio: BluetoothGattCharacteristic, device: BluetoothDevice, name: String): Boolean {
            val first = read(g, fromRadio)
            if (first?.status == BluetoothGatt.GATT_SUCCESS) { first.value?.takeIf { it.isNotEmpty() }?.let(onFrame); return true }
            val authError = first != null &&
                (first.status == GATT_INSUFFICIENT_AUTHENTICATION || first.status == GATT_INSUFFICIENT_ENCRYPTION || first.status == GATT_AUTH_FAIL)
            val pairingRuns = first == null && connected && device.bondState == BluetoothDevice.BOND_BONDING
            if (!authError && !pairingRuns) return false
            publish(LinkState(LinkStatus.PAIRING, name))
            if (device.bondState == BluetoothDevice.BOND_NONE) runCatching { device.createBond() }
            val end = System.currentTimeMillis() + 60_000
            while (running && connected && device.bondState != BluetoothDevice.BOND_BONDED && System.currentTimeMillis() < end) sleep(500)
            if (device.bondState != BluetoothDevice.BOND_BONDED || !connected) return false
            // The read held during the pairing may still answer by itself – take that one, else read again
            val r = (if (first == null) await("read", 3_000) else null)?.takeIf { it.status == BluetoothGatt.GATT_SUCCESS }
                ?: read(g, fromRadio) ?: return false
            if (r.status != BluetoothGatt.GATT_SUCCESS) return false
            r.value?.takeIf { it.isNotEmpty() }?.let(onFrame)
            return true
        }

        /** Reads FromRadio until it is empty; false if the link broke. */
        private fun drain(g: BluetoothGatt, fromRadio: BluetoothGattCharacteristic): Boolean {
            repeat(MAX_READS) {
                if (!running || !connected) return false
                val r = read(g, fromRadio) ?: return false
                if (r.status != BluetoothGatt.GATT_SUCCESS) return false
                val v = r.value
                if (v == null || v.isEmpty()) return true
                runCatching { onFrame(v) }.onFailure { e -> Log.w(TAG, "frame", e) }
            }
            return true
        }

        private fun read(g: BluetoothGatt, c: BluetoothGattCharacteristic): GattResult.Done? {
            results.clear()
            if (!g.readCharacteristic(c)) return null
            return await("read", OP_MS)
        }

        private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray): Boolean {
            results.clear()
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(c, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; c.value = value; g.writeCharacteristic(c) }
            }
            return started && await("write", OP_MS)?.status == BluetoothGatt.GATT_SUCCESS
        }

        private fun subscribe(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            g.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(CCCD) ?: return
            results.clear()
            val v = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { d.value = v; g.writeDescriptor(d) }
            }
            // Without notifications the loop still reads every few seconds
            if (started) await<GattResult.Done>(OP_MS)
        }

        private inline fun <reified T : GattResult> await(ms: Long): T? {
            val end = System.currentTimeMillis() + ms
            while (running) {
                val left = end - System.currentTimeMillis()
                if (left <= 0) return null
                when (val r = results.poll(left, TimeUnit.MILLISECONDS)) {
                    null -> return null
                    is T -> return r
                    is GattResult.Connection -> if (!r.connected) return null
                    else -> {}
                }
            }
            return null
        }

        private fun await(what: String, ms: Long): GattResult.Done? {
            val end = System.currentTimeMillis() + ms
            while (running) {
                val left = end - System.currentTimeMillis()
                if (left <= 0) return null
                when (val r = results.poll(left, TimeUnit.MILLISECONDS)) {
                    null -> return null
                    is GattResult.Done -> if (r.what == what) return r
                    is GattResult.Connection -> if (!r.connected) return null
                }
            }
            return null
        }
    }

    private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private const val GATT_INSUFFICIENT_AUTHENTICATION = 5
    private const val GATT_INSUFFICIENT_ENCRYPTION = 15
    private const val GATT_AUTH_FAIL = 137
    private const val RETRY_MS = 5_000L
    private const val CONNECT_MS = 15_000L
    private const val OP_MS = 5_000L
    /** Reads FromRadio this often even without a notification. */
    private const val POLL_MS = 5_000L
    /** Frames per drain at most (the node list after connecting can be long). */
    private const val MAX_READS = 400
}
