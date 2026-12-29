package app.northstar.camera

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
import android.os.SystemClock
import app.northstar.core.camera.CameraLink
import app.northstar.core.camera.CameraProtocol
import app.northstar.core.camera.CameraRadio
import app.northstar.core.camera.SearchBudget
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Reaches one paired camera over Bluetooth LE. Everything blocks and belongs to the camera's thread. */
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
        val scanner = on.bluetoothLeScanner ?: error("Bluetooth is off")
        val beacon = if (wake) call() else null
        try {
            val pause = searches.waitMs(SystemClock.elapsedRealtime())
            val from = SystemClock.elapsedRealtime() + pause
            while (SystemClock.elapsedRealtime() < from) { if (!wanted()) return false; Thread.sleep(100) }
            val seen = LinkedBlockingQueue<Any>()
            val cb = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    if (result.device.address == address || result.scanRecord?.deviceName == name) seen.offer(result.device)
                }
                override fun onScanFailed(errorCode: Int) { seen.offer(errorCode) }
            }
            // Not filtered by Android: the camera has shown itself reliably this way in the field test
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
            try {
                val end = SystemClock.elapsedRealtime() + ms
                while (wanted() && SystemClock.elapsedRealtime() < end) when (val r = seen.poll(200, TimeUnit.MILLISECONDS)) {
                    null -> {}
                    is BluetoothDevice -> { log("visible"); device = r; return true }
                    else -> { log("search failed, error $r"); error("The Bluetooth search failed") }
                }
                return false
            } finally {
                runCatching { scanner.stopScan(cb) }
            }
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

    override fun open(): CameraLink? {
        val d = device ?: return null
        val l = BleLink(context, d, log)
        link = l
        // One at a time: Android's Bluetooth stumbles over two connections being made at once
        val problem = synchronized(connecting) { l.open() }
        if (problem != null) { log(problem); close(); return null }
        return l
    }

    override fun close() { link?.close(); link = null }

    private companion object {
        val searches = SearchBudget()
        val connecting = Any()
    }
}
