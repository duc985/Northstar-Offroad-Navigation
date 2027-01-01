package app.northstar.phone

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal fun BluetoothDevice.looksLikeIphone(): Boolean = try {
    bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE || name?.contains("iPhone", true) == true
} catch (_: SecurityException) { false }

/**
 * Finds the iPhone the first time: this tablet searches for it like Android's own settings, or it lets itself be found. Only while
 * the rider has the card for it open, and for a few minutes at most. Main thread.
 */
@SuppressLint("MissingPermission", "StaticFieldLeak") // the page asks first; application context
internal object PhonePairing {
    enum class Step { IDLE, SEARCHING, FOUND, PAIRING, WAITING }
    class Candidate(val name: String, val address: String, val paired: Boolean)
    data class View(val step: Step = Step.IDLE, val found: List<Candidate> = emptyList(), val problem: String? = null)

    private val _view = MutableStateFlow(View())
    val view: StateFlow<View> = _view

    private val main = Handler(Looper.getMainLooper())
    private var context: Context? = null
    private var pairing: String? = null

    /** From Android 12 on; before, the permissions of the manifest are enough. */
    val permissions: Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE) else emptyArray()

    fun allowed(c: Context) = permissions.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adapter(c: Context): BluetoothAdapter? = c.getSystemService(BluetoothManager::class.java)?.adapter

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            @Suppress("DEPRECATION")
            val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            when (i.action) {
                BluetoothDevice.ACTION_FOUND -> if (d != null) offer(d)
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> endSearch()
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (d != null && d.address == pairing) when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)) {
                    BluetoothDevice.BOND_BONDED -> { cancel(); PhoneHub.use(d.address) }
                    BluetoothDevice.BOND_NONE -> { pairing = null; _view.value = _view.value.copy(step = Step.FOUND, problem = "The iPhone did not pair. Confirm on both devices and try again.") }
                }
            }
        }
    }

    private fun offer(d: BluetoothDevice) {
        val v = _view.value
        if (!d.looksLikeIphone() || v.found.any { it.address == d.address }) return
        _view.value = v.copy(found = v.found + Candidate(d.name ?: "iPhone", d.address, d.bondState == BluetoothDevice.BOND_BONDED))
    }

    fun search(c: Context) {
        cancel()
        val a = adapter(c)
        if (a?.isEnabled != true) { _view.value = View(problem = BLUETOOTH_OFF); return }
        val f = IntentFilter(BluetoothDevice.ACTION_FOUND).apply { addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED); addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED) }
        // Exported: Bluetooth is a process of its own. Only Android itself can send these.
        ContextCompat.registerReceiver(c, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        context = c
        _view.value = View(Step.SEARCHING)
        a.bondedDevices.orEmpty().forEach(::offer)
        if (a.startDiscovery()) main.postDelayed(searchEnd, SEARCH_MS)
        else _view.value = _view.value.copy(step = Step.FOUND, problem = "The search did not start. Switch Bluetooth off and on.")
    }

    private val searchEnd = Runnable { endSearch() }
    private fun endSearch() {
        main.removeCallbacks(searchEnd)
        if (_view.value.step != Step.SEARCHING) return
        context?.let { c -> runCatching { adapter(c)?.cancelDiscovery() } }
        _view.value = _view.value.copy(step = Step.FOUND)
    }

    fun pick(address: String) {
        val c = context ?: return
        endSearch()
        val d = adapter(c)?.getRemoteDevice(address) ?: return
        if (d.bondState == BluetoothDevice.BOND_BONDED) { cancel(); PhoneHub.use(address); return }
        pairing = address
        _view.value = _view.value.copy(step = Step.PAIRING, problem = null)
        if (!d.createBond()) { pairing = null; _view.value = _view.value.copy(step = Step.FOUND, problem = "Android did not start pairing. Switch Bluetooth off and on.") }
    }

    /** The other way round: the iPhone finds this tablet. */
    fun beFound(c: Context) {
        cancel()
        if (adapter(c)?.isEnabled != true) { _view.value = View(problem = BLUETOOTH_OFF); return }
        _view.value = View(Step.WAITING)
        PhoneHub.waitForNew()
        main.postDelayed(waitEnd, WAIT_MS)
    }

    private val waitEnd = Runnable { cancel(); _view.value = View(problem = "No iPhone came. Try again with its Bluetooth settings open.") }

    /** Ends whatever goes on here; an iPhone that has been paired stays. */
    fun cancel() {
        main.removeCallbacks(searchEnd)
        main.removeCallbacks(waitEnd)
        context?.let { c ->
            runCatching { c.unregisterReceiver(receiver) }
            runCatching { adapter(c)?.cancelDiscovery() }
        }
        context = null
        pairing = null
        if (_view.value.step == Step.WAITING && PhoneHub.address.value == null) { Log.i("NorthstarPhone", "no longer waiting for a new iPhone"); PhoneHub.disconnect() }
        _view.value = View()
    }

    private const val BLUETOOTH_OFF = "Bluetooth is off. Switch it on first."
    private const val SEARCH_MS = 20_000L
    private const val WAIT_MS = 180_000L
}
