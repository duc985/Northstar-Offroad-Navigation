package app.northstar.goprotest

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
import app.northstar.core.gopro.GoProChannel
import app.northstar.core.gopro.GoProLink
import app.northstar.core.gopro.GoProPacket
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Bluetooth LE connection to one GoPro. [open] and [write] block and belong to the camera's thread. */
@SuppressLint("MissingPermission") // asked for before the search
class BleLink(
    private val context: Context, private val device: BluetoothDevice, private val log: (String) -> Unit,
    /** Android is pairing now: the tester may have to confirm. */
    private val onPairing: (Boolean) -> Unit = {},
) : GoProLink {
    override val incoming = LinkedBlockingQueue<GoProPacket>()
    @Volatile override var up = false
        private set

    private class Done(val what: String, val status: Int)
    private val done = LinkedBlockingQueue<Done>()
    private var gatt: BluetoothGatt? = null
    private val outs = HashMap<GoProChannel, BluetoothGattCharacteristic>()

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            val now = newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS
            log("connection: state $newState, status $status")
            up = now
            done.offer(Done(if (now) "connected" else "lost", status))
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { done.offer(Done("services", status)) }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { done.offer(Done("subscribe", status)) }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { done.offer(Done("write", status)) }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = came(c, value)
        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) c.value?.let { came(c, it.clone()) }
        }
    }

    private fun came(c: BluetoothGattCharacteristic, value: ByteArray) {
        val channel = goProId(c.uuid)?.let(GoProChannel::ofResponse) ?: return // e.g. the standard battery service
        incoming.offer(GoProPacket(channel, value))
    }

    /** Connects, pairs if needed and listens to the camera; null = ready, else what went wrong. */
    fun open(attempts: Int, stillWanted: () -> Boolean): String? {
        var problem = "?"
        for (attempt in 1..attempts) { // Android's Bluetooth often fails the first time (status 133)
            if (!stillWanted()) return "cancelled"
            log("connecting, attempt $attempt, ${if (bonded) "paired" else "not paired"} with this device")
            problem = attempt(stillWanted) ?: return null
            log("failed: $problem")
            close()
            Thread.sleep(1_000)
        }
        return problem
    }

    private val bonded get() = device.bondState == BluetoothDevice.BOND_BONDED

    private fun attempt(stillWanted: () -> Boolean): String? {
        done.clear()
        incoming.clear()
        @Suppress("DEPRECATION") // its replacement needs Android 17
        val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return "Bluetooth is off"
        gatt = g
        // Android itself gives up after about 30 s
        await("connected", 35_000) ?: return "no connection (camera out of reach, connected to another app, or asleep for more than 8 hours?)"
        if (!bonded) pair(stillWanted)?.let { return it }
        if (!g.discoverServices() || await("services", 15_000)?.status != 0) return "the camera did not list its services"
        for (s in g.services) log("service ${short(s.uuid)}: " + s.characteristics.joinToString { "${short(it.uuid)}/%02X".format(it.properties) })
        outs.clear()
        for (s in g.services) for (c in s.characteristics) GoProChannel.entries.find { it.request == goProId(c.uuid) }?.let { outs[it] = c }
        if (GoProChannel.COMMAND !in outs || GoProChannel.QUERY !in outs || GoProChannel.SETTING !in outs) return "this is no GoPro, or one that is too old (service FEA6 is incomplete)"
        // GoPro: listen to everything that can report, anew for each connection
        for (s in g.services) for (c in s.characteristics) {
            if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0) continue
            val d = c.getDescriptor(CCCD) ?: continue
            g.setCharacteristicNotification(c, true)
            val r = if (subscribe(g, d)) await("subscribe", 5_000) else null
            if (r?.status == 0) continue
            log("subscribing to ${short(c.uuid)} failed (status ${r?.status})")
            if (!up) return "the camera ended the connection. $PAIR_AGAIN"
            val needed = goProId(c.uuid)?.let(GoProChannel::ofResponse)
            if (needed != null && needed != GoProChannel.NETWORK) return "the camera does not let this device listen (status ${r?.status}). $PAIR_AGAIN"
        }
        return if (up) null else "connection lost"
    }

    private fun pair(stillWanted: () -> Boolean): String? {
        log("pairing")
        onPairing(true)
        try {
            if (device.bondState == BluetoothDevice.BOND_NONE && !device.createBond()) return "Android refused to pair"
            val end = System.nanoTime() + 45_000_000_000
            var begun = false
            while (System.nanoTime() < end && up && stillWanted()) {
                when (device.bondState) {
                    BluetoothDevice.BOND_BONDED -> { log("paired"); return null }
                    BluetoothDevice.BOND_BONDING -> begun = true
                    else -> if (begun) return "pairing was refused. $PAIRING_MODE"
                }
                Thread.sleep(100)
            }
            return if (!up) "the camera ended the connection while pairing. $PAIRING_MODE" else "pairing took too long. $PAIRING_MODE"
        } finally { onPairing(false) }
    }

    override fun write(channel: GoProChannel, packet: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = outs[channel] ?: return false
        if (!up) return false
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        done.removeAll { it.what != "lost" }
        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, packet, type) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run { c.writeType = type; c.value = packet; g.writeCharacteristic(c) }
        }
        val r = if (started) await("write", 5_000) else null
        if (r?.status != 0) log("write to $channel failed (started $started, status ${r?.status})")
        return r?.status == 0
    }

    fun close() {
        if (gatt != null) log("connection closed by this app")
        up = false
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        outs.clear()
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

    companion object {
        /** The service GoPros announce. */
        val SERVICE: UUID = UUID.fromString("0000fea6-0000-1000-8000-00805f9b34fb")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val PAIRING_MODE = "Is the camera in pairing mode?"
        private const val PAIR_AGAIN = "If this repeats: remove the GoPro in Android's Bluetooth settings, then pair again"
        private val GOPRO = Regex("b5f9([0-9a-f]{4})-aa8d-11e3-9046-0002a5d5c51b")

        /** 0x0072 for b5f90072-…; null = not one of GoPro's. */
        private fun goProId(u: UUID): Int? = GOPRO.matchEntire(u.toString())?.groupValues?.get(1)?.toInt(16)
        private fun short(u: UUID) = goProId(u)?.let { "GP-%04X".format(it) }
            ?: u.toString().let { if (it.endsWith("-0000-1000-8000-00805f9b34fb")) it.substring(4, 8).uppercase() else it }
    }
}
