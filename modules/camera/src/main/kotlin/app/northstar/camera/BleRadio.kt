package app.northstar.camera

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import app.northstar.core.camera.CameraProtocol
import app.northstar.core.camera.CameraRadio
import app.northstar.core.camera.CameraTalk
import app.northstar.core.camera.TalkNeeds
import app.northstar.core.camera.insta360Talk

/** Reaches one paired Insta360 over Bluetooth LE. Everything blocks and belongs to the camera's thread. */
@SuppressLint("MissingPermission") // checked in [find], everything else comes after it
internal class BleRadio(private val context: Context, private val name: String, private val address: String, private val log: (String) -> Unit) : CameraRadio {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager?.adapter
    private var device: BluetoothDevice? = null
    private var link: BleLink? = null

    override fun find(wake: Boolean, ms: Long, wanted: () -> Boolean): Boolean {
        check(CameraHub.allowed(context)) { "Northstar needs “Nearby devices” (Bluetooth)" }
        val on = adapter?.takeIf { it.isEnabled } ?: error("Bluetooth is off")
        // Held by another app on this device (the Insta360 app): then it doesn't show itself in a search
        manager?.getConnectedDevices(BluetoothProfile.GATT)?.firstOrNull { it.address == address }?.let { device = it; return true }
        val beacon = if (wake) call() else null
        try {
            device = BleScan.find(on, address, name, ms, wanted, log)
            return device != null
        } finally {
            beacon?.let { b -> runCatching { on.bluetoothLeAdvertiser?.stopAdvertising(b) } }
        }
    }

    /** Starts the wake signal; null = this device can't send it, then an awake camera is found all the same. */
    private fun call(): AdvertiseCallback? {
        val data = CameraProtocol.wakeData(name) ?: return null
        val advertiser = adapter?.bluetoothLeAdvertiser ?: run { log("no wake signal on this device"); return null }
        val cb = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) = log("wake signal refused, error $errorCode")
        }
        // Connectable and fast like the maker's remote: a sleeping camera listens only now and then
        val settings = AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).setConnectable(true).setTimeout(0).build()
        advertiser.startAdvertising(settings, AdvertiseData.Builder().addManufacturerData(CameraProtocol.WAKE_COMPANY, data).build(), cb)
        return cb
    }

    override fun open(need: TalkNeeds): CameraTalk? {
        val d = device ?: return null
        val l = BleLink(context, d, log)
        link = l
        val problem = synchronized(BleScan.connecting) { l.open() }
        if (problem != null) { log(problem); close(); return null }
        return insta360Talk(l, need)
    }

    override fun close() { link?.close(); link = null }
}
