package app.northstar.cameratest

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import app.northstar.core.camera.CameraLink
import app.northstar.core.camera.CameraProtocol
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Bluetooth LE connection to one camera. [open] and [write] block and belong to the camera's thread. */
@SuppressLint("MissingPermission") // asked for before the search
class BleLink(private val context: Context, private val device: BluetoothDevice, private val log: (String) -> Unit) : CameraLink {
    val address: String get() = device.address
    override val incoming = LinkedBlockingQueue<ByteArray>()
    @Volatile override var up = false
        private set
    /** Called once when an open connection breaks. Bluetooth thread. */
    var onLost: () -> Unit = {}

    private class Done(val what: String, val status: Int, val value: ByteArray? = null)
    private val done = LinkedBlockingQueue<Done>()
    private var gatt: BluetoothGatt? = null
    private var out: BluetoothGattCharacteristic? = null
    private var payload = 20
    @Volatile private var ready = false

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            val now = newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS
            log("connection: state $newState, status $status")
            val lost = up && !now
            up = now
            done.offer(Done(if (now) "connected" else "lost", status))
            if (lost && ready) { ready = false; onLost() }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            log("MTU $mtu, status $status")
            if (status == BluetoothGatt.GATT_SUCCESS) payload = (mtu - 3).coerceIn(20, 500)
            done.offer(Done("mtu", status))
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { done.offer(Done("services", status)) }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { done.offer(Done("subscribe", status)) }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { done.offer(Done("write", status)) }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) { done.offer(Done("read", status, value)) }
        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) done.offer(Done("read", status, c.value))
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { incoming.offer(value) }
        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) c.value?.let { incoming.offer(it.clone()) }
        }
    }

    /** Connects, looks at what the camera offers and listens to it; null = ready, else what went wrong. */
    fun open(attempts: Int = 3): String? {
        var problem = "?"
        for (attempt in 1..attempts) { // Android's Bluetooth often fails the first time (status 133)
            log("connecting, attempt $attempt")
            problem = attempt() ?: run { ready = true; return if (up) null else "connection lost" }
            log("failed: $problem")
            close()
            Thread.sleep(1_000)
        }
        return problem
    }

    private fun attempt(): String? {
        done.clear()
        incoming.clear()
        val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return "Bluetooth is off"
        gatt = g
        await("connected", 15_000) ?: return "no connection (camera off, too far away or connected to another app?)"
        g.requestMtu(247)
        await("mtu", 5_000) // without it: small pieces
        if (!g.discoverServices() || await("services", 15_000)?.status != 0) return "the camera did not list its services"
        for (s in g.services) log("service ${short(s.uuid)}: " + s.characteristics.joinToString { "${short(it.uuid)}/%02X".format(it.properties) })
        readInfo(g)
        val service = g.getService(UUID.fromString(CameraProtocol.SERVICE_UUID)) ?: return "no camera control service (BE80) – not a supported camera?"
        out = service.getCharacteristic(UUID.fromString(CameraProtocol.WRITE_UUID)) ?: return "BE81 is missing"
        val notify = service.getCharacteristic(UUID.fromString(CameraProtocol.NOTIFY_UUID)) ?: return "BE82 is missing"
        g.setCharacteristicNotification(notify, true)
        val d = notify.getDescriptor(CCCD) ?: return "BE82 cannot be subscribed"
        val status = if (subscribe(g, d)) await("subscribe", 5_000)?.status else -1
        return if (status == 0) null else "subscribing failed (status $status)"
    }

    /** Firmware, model and battery from the standard services, as far as the camera has them – for the report. */
    private fun readInfo(g: BluetoothGatt) {
        for ((service, chars) in listOf(0x180A to listOf(0x2A24, 0x2A26, 0x2A27, 0x2A28), 0x180F to listOf(0x2A19))) {
            val s = g.getService(uuid(service)) ?: continue
            for (id in chars) {
                val c = s.getCharacteristic(uuid(id)) ?: continue
                if (c.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0 || !g.readCharacteristic(c)) continue
                val r = await("read", 3_000) ?: return
                val v = r.value ?: ByteArray(0)
                log("info %04X (status ${r.status}): ".format(id) + if (id == 0x2A19) "${v.firstOrNull()?.toInt()} %" else String(v, Charsets.UTF_8).filter { it >= ' ' })
            }
        }
    }

    override fun write(frame: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = out ?: return false
        if (!up) return false
        // The Ace Pro 2 offers only writes with an answer; one without would vanish silently
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        var at = 0
        while (at < frame.size) {
            val piece = frame.copyOfRange(at, minOf(at + payload, frame.size))
            done.clear()
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(c, piece, type) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { c.writeType = type; c.value = piece; g.writeCharacteristic(c) }
            }
            val r = if (started) await("write", 5_000) else null
            if (r?.status != 0) { log("write failed (started $started, status ${r?.status})"); return false }
            at += piece.size
        }
        return true
    }

    fun close() {
        if (gatt != null) log("connection closed by this app")
        ready = false
        up = false
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        out = null
        payload = 20
    }

    private fun subscribe(g: BluetoothGatt, d: BluetoothGattDescriptor): Boolean {
        val v = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
        else @Suppress("DEPRECATION") run { d.value = v; g.writeDescriptor(d) }
    }

    /** Waits for Bluetooth to finish [what]; null = took too long or the connection broke. */
    private fun await(what: String, ms: Long): Done? {
        val end = System.nanoTime() + ms * 1_000_000
        while (true) {
            val r = done.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS) ?: return null
            if (r.what == what) return r
            if (r.what == "lost") return null
        }
    }

    private companion object {
        fun uuid(short: Int): UUID = UUID.fromString("0000%04x-0000-1000-8000-00805f9b34fb".format(short))
        val CCCD: UUID = uuid(0x2902)
        fun short(u: UUID) = u.toString().let { if (it.endsWith("-0000-1000-8000-00805f9b34fb")) it.substring(4, 8).uppercase() else it }
    }
}
