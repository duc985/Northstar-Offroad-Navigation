package app.northstar.camera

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
import app.northstar.core.camera.TalkNeeds
import app.northstar.core.gopro.GoProChannel
import app.northstar.core.gopro.GoProLink
import app.northstar.core.gopro.GoProPacket
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Bluetooth LE connection to one GoPro, paired with this device by Android. [open] and [write] block and belong to the camera's
 * thread. The test app (tools/goprotest) has the same with more for its report.
 */
@SuppressLint("MissingPermission") // checked in GoProRadio
internal class GoProBleLink(private val context: Context, private val device: BluetoothDevice, private val log: (String) -> Unit) : GoProLink {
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

    /** Only the connection, for [ms] at most; null = up, else what went wrong. */
    fun connect(ms: Long, wanted: () -> Boolean): String? {
        done.clear()
        incoming.clear()
        @Suppress("DEPRECATION") // its replacement needs Android 17
        val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return "Bluetooth is off"
        gatt = g
        await("connected", ms, wanted) ?: return "no connection (camera out of reach or connected to another app?)"
        return null
    }

    /** Connects unless it is [up] already, pairs if needed and listens to the camera; null = ready, else what went wrong. */
    fun open(need: TalkNeeds): String? {
        var problem = "?"
        for (attempt in 1..ATTEMPTS) { // Android's Bluetooth often fails the first time (status 133)
            if (!need.wanted()) return "called off"
            problem = attempt(need) ?: return null
            log("attempt $attempt failed: $problem")
            close()
            Thread.sleep(1_000)
        }
        return problem
    }

    private fun attempt(need: TalkNeeds): String? {
        if (!up) synchronized(BleScan.connecting) { connect(15_000, need.wanted) }?.let { return it }
        val g = gatt ?: return "connection lost"
        if (device.bondState != BluetoothDevice.BOND_BONDED && !pair(need)) return "called off"
        if (!g.discoverServices() || await("services", 15_000)?.status != 0) return "the camera did not list its services"
        outs.clear()
        for (s in g.services) for (c in s.characteristics) GoProChannel.entries.find { it.request == goProId(c.uuid) }?.let { outs[it] = c }
        if (GoProChannel.COMMAND !in outs || GoProChannel.QUERY !in outs || GoProChannel.SETTING !in outs) return "this GoPro is too old (its Bluetooth service is incomplete)"
        // GoPro: listen to everything that can report, anew for each connection
        for (s in g.services) for (c in s.characteristics) {
            if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0) continue
            val d = c.getDescriptor(CCCD) ?: continue
            g.setCharacteristicNotification(c, true)
            val r = if (subscribe(g, d)) await("subscribe", 5_000) else null
            if (r?.status == 0) continue
            if (!up) return "connection lost"
            val needed = goProId(c.uuid)?.let(GoProChannel::ofResponse)
            if (needed != null && needed != GoProChannel.NETWORK) return "the camera does not let this device listen (status ${r?.status})"
        }
        return if (up) null else "connection lost"
    }

    /** False = called off. Throws with a text for the rider: without pairing a GoPro answers nothing, and trying again would only ask again. */
    private fun pair(need: TalkNeeds): Boolean {
        log("pairing")
        need.onPrompt("If Android or the camera asks, confirm the pairing.")
        try {
            if (device.bondState == BluetoothDevice.BOND_NONE && !device.createBond()) error(PAIRING_FAILED)
            val end = System.nanoTime() + 45_000_000_000
            var begun = false
            while (System.nanoTime() < end && up && need.wanted()) {
                when (device.bondState) {
                    BluetoothDevice.BOND_BONDED -> { log("paired"); return true }
                    BluetoothDevice.BOND_BONDING -> begun = true
                    else -> if (begun) break
                }
                Thread.sleep(100)
            }
            if (!need.wanted()) return false
            error(PAIRING_FAILED)
        } finally { need.onPrompt(null) }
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

    /** Waits for Bluetooth to finish [what]; null = took too long, called off or the connection broke. */
    private fun await(what: String, ms: Long, wanted: () -> Boolean = { true }): Done? {
        val end = System.nanoTime() + ms * 1_000_000
        while (wanted()) {
            val left = end - System.nanoTime()
            if (left <= 0) return null
            val r = done.poll(left.coerceAtMost(200_000_000), TimeUnit.NANOSECONDS) ?: continue
            if (r.what == what) return r
            if (r.what == "lost") return null
        }
        return null
    }

    companion object {
        /** The service GoPros announce. */
        val SERVICE: UUID = UUID.fromString("0000fea6-0000-1000-8000-00805f9b34fb")
        private const val ATTEMPTS = 2
        private const val PAIRING_FAILED = "Pairing failed. Put the camera into pairing mode (in its connection menu) and try again. If it keeps failing, remove the GoPro in Android’s Bluetooth settings first."
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val GOPRO = Regex("b5f9([0-9a-f]{4})-aa8d-11e3-9046-0002a5d5c51b")

        /** 0x0072 for b5f90072-…; null = not one of GoPro's. */
        private fun goProId(u: UUID): Int? = GOPRO.matchEntire(u.toString())?.groupValues?.get(1)?.toInt(16)
    }
}
