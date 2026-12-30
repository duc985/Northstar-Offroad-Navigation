package app.northstar.cameratest

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import app.northstar.core.camera.CameraProtocol
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Finds one known camera and sends it the wake signal. Everything blocks and belongs to the camera's thread. */
@SuppressLint("MissingPermission") // asked for before
class Waker(context: Context, private val name: String, private val address: String, private val log: (String) -> Unit) {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager?.adapter
    private val advertiser get() = adapter?.takeIf { it.isEnabled }?.bluetoothLeAdvertiser
    private val started = LinkedBlockingQueue<Int>()

    private val beacon = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) { started.offer(0) }
        override fun onStartFailure(errorCode: Int) { started.offer(errorCode) }
    }

    /** The camera if another app on this device (the Insta360 app) is connected to it: then it doesn't show itself in a search. */
    fun usedByOtherApp(): BluetoothDevice? = manager?.getConnectedDevices(BluetoothProfile.GATT)?.firstOrNull { it.address == address }

    /** Listens until the camera shows itself; null = nothing within [ms]. Throws when the search cannot start. */
    fun look(ms: Long, running: () -> Boolean): BluetoothDevice? {
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: error("Bluetooth is off")
        val seen = LinkedBlockingQueue<Any>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                if (d.address == address || result.scanRecord?.deviceName == name) {
                    if (seen.isEmpty()) log("camera visible, ${result.rssi} dBm")
                    seen.offer(d)
                }
            }
            override fun onScanFailed(errorCode: Int) { seen.offer(errorCode) }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        try {
            val end = System.nanoTime() + ms * 1_000_000
            while (running() && System.nanoTime() < end) when (val r = seen.poll(200, TimeUnit.MILLISECONDS)) {
                null -> {}
                is BluetoothDevice -> return r
                else -> error("the search failed (error $r)")
            }
            return null
        } finally {
            runCatching { scanner.stopScan(cb) }
        }
    }

    /** Starts the wake signal; null = it is on the air, else why not. End it with [quiet]. */
    fun call(): String? {
        val data = CameraProtocol.wakeData(name) ?: return "the name \"$name\" does not end with six characters of the serial number"
        val a = advertiser ?: return "this device cannot send Bluetooth signals of its own"
        // Connectable and fast like the maker's remote: a sleeping camera listens only now and then
        val settings = AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).setConnectable(true).setTimeout(0).build()
        started.clear()
        a.startAdvertising(settings, AdvertiseData.Builder().addManufacturerData(CameraProtocol.WAKE_COMPANY, data).build(), beacon)
        return when (val code = started.poll(6, TimeUnit.SECONDS)) {
            0 -> { log("wake signal on  ${CameraProtocol.hex(data)}"); null }
            else -> { quiet(); "Android refused the wake signal (error ${code ?: "timeout"})" }
        }
    }

    fun quiet() { runCatching { advertiser?.stopAdvertising(beacon) }; log("wake signal off") }

    companion object {
        /** For the report: some devices can listen but not send. */
        fun ability(context: Context): String {
            val a = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return "no Bluetooth"
            return if (!a.isEnabled) "unknown (Bluetooth off)" else if (a.bluetoothLeAdvertiser != null) "yes" else "NO"
        }
    }
}
