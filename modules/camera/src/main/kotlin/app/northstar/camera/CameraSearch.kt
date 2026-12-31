package app.northstar.camera

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import app.northstar.core.camera.CameraMaker
import kotlinx.coroutines.delay

/** A camera nearby that is switched on. */
internal data class FoundCamera(val name: String, val address: String, val maker: CameraMaker)

/** Looks for switched-on cameras for [ms] and reports every new one on the main thread; the result is a problem or null. */
@SuppressLint("MissingPermission") // asked for by the page first
internal suspend fun searchCameras(context: Context, ms: Long, onFound: (FoundCamera) -> Unit): String? {
    val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return "Switch Bluetooth on first."
    val main = Handler(Looper.getMainLooper())
    val seen = HashSet<String>()
    var problem: String? = null
    val cb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = (result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()).orEmpty().trim()
            val maker = CameraMaker.of(name, goProService = result.scanRecord?.serviceUuids?.contains(GOPRO_SERVICE) == true) ?: return
            main.post { if (seen.add(result.device.address)) onFound(FoundCamera(name.take(60).ifEmpty { maker.label }, result.device.address, maker)) }
        }
        override fun onScanFailed(errorCode: Int) { problem = "The Bluetooth search failed (error $errorCode)." }
    }
    return try {
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        delay(ms)
        problem
    } catch (_: SecurityException) {
        "Northstar needs “Nearby devices” (Bluetooth)."
    } finally {
        runCatching { scanner.stopScan(cb) }
    }
}

private val GOPRO_SERVICE = ParcelUuid(GoProBleLink.SERVICE)
