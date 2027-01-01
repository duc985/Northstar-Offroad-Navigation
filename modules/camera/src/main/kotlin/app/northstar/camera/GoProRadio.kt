package app.northstar.camera

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.SystemClock
import app.northstar.core.camera.CameraRadio
import app.northstar.core.camera.CameraTalk
import app.northstar.core.camera.TalkNeeds
import app.northstar.core.gopro.GoProTalk

/**
 * Reaches one paired GoPro over Bluetooth LE. A sleeping one needs no wake signal: it goes on showing itself (GoPro: for 8 hours)
 * and the connection wakes it. Everything blocks and belongs to the camera's thread.
 */
@SuppressLint("MissingPermission") // checked in [find], everything else comes after it
internal class GoProRadio(private val context: Context, private val name: String, private val address: String, private val log: (String) -> Unit) : CameraRadio {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager?.adapter
    private var device: BluetoothDevice? = null
    private var link: GoProBleLink? = null

    /** [wake] makes no difference: asking a sleeping GoPro anything wakes it. The keeper asks a lost one only until it answers. */
    override fun find(wake: Boolean, ms: Long, wanted: () -> Boolean): Boolean {
        check(CameraHub.allowed(context)) { "Northstar needs “Nearby devices” (Bluetooth)" }
        val on = adapter?.takeIf { it.isEnabled } ?: error("Bluetooth is off")
        // Held by another app on this device (GoPro's): then it doesn't show itself in a search
        manager?.getConnectedDevices(BluetoothProfile.GATT)?.firstOrNull { it.address == address }?.let { device = it; return true }
        val end = SystemClock.elapsedRealtime() + ms
        val known = on.getRemoteDevice(address)
        val paired = known.bondState == BluetoothDevice.BOND_BONDED
        // The name only counts until it is paired: "GoPro 1234" may be somebody else's
        BleScan.find(on, address, if (paired) NOBODY else name, if (paired) minOf(ms, SEARCH_MS) else ms, wanted, log)?.let { device = it; return true }
        if (!paired || !wanted()) return false
        // Woken in the field test by connecting without a search; whether a sleeping one shows up in a search is not known
        log("not seen, trying to connect all the same")
        val l = GoProBleLink(context, known, log)
        if (l.connect((end - SystemClock.elapsedRealtime()).coerceIn(5_000, 20_000), wanted) != null) { l.close(); return false }
        device = known; link = l
        return true
    }

    override fun open(need: TalkNeeds): CameraTalk? {
        val d = device ?: return null
        val l = link?.takeIf { it.up } ?: run { link?.close(); GoProBleLink(context, d, log) }
        link = l
        l.open(need)?.let { problem -> log(problem); close(); return null }
        return GoProTalk(l, need)
    }

    override fun close() { link?.close(); link = null }

    private companion object {
        const val SEARCH_MS = 12_000L
        const val NOBODY = "\u0000"
    }
}
