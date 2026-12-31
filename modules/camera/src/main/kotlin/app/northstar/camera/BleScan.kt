package app.northstar.camera

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.SystemClock
import app.northstar.core.camera.SearchBudget
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Shared by all cameras, whoever made them. */
internal object BleScan {
    private val searches = SearchBudget()
    /** One at a time: Android's Bluetooth stumbles over two connections being made at once. */
    val connecting = Any()

    /** Waits until the camera with this [address] or [name] shows itself; null = not within [ms] or no longer [wanted]. */
    @SuppressLint("MissingPermission") // checked by the caller
    fun find(adapter: BluetoothAdapter, address: String, name: String, ms: Long, wanted: () -> Boolean, log: (String) -> Unit): BluetoothDevice? {
        val scanner = adapter.bluetoothLeScanner ?: error("Bluetooth is off")
        val pause = searches.waitMs(SystemClock.elapsedRealtime())
        val from = SystemClock.elapsedRealtime() + pause
        while (SystemClock.elapsedRealtime() < from) { if (!wanted()) return null; Thread.sleep(100) }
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
                is BluetoothDevice -> { log("visible"); return r }
                else -> { log("search failed, error $r"); error("The Bluetooth search failed") }
            }
            return null
        } finally {
            runCatching { scanner.stopScan(cb) }
        }
    }
}
