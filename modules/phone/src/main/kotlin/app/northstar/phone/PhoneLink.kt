package app.northstar.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.northstar.core.camera.CameraProtocol
import app.northstar.core.mesh.MeshProtocol
import app.northstar.core.phone.Ancs
import app.northstar.core.phone.AncsSession
import app.northstar.core.phone.PhoneNote
import java.util.UUID

/** How things stand with the iPhone. */
internal enum class LinkState {
    OFF, NO_BLUETOOTH,
    /** The pairing was removed in Android's settings. */
    UNPAIRED,
    WAITING, CONNECTING, PAIRING, ASKING,
    /** Connected, but iOS does not share its notifications with this device. */
    REFUSED,
    LISTENING;

    val connected get() = this == ASKING || this == REFUSED || this == LISTENING
}

/**
 * The Bluetooth LE connection to one iPhone, kept until [stop]: after a loss the tablet both calls the iPhone and lets itself be found.
 * Everything runs on one thread of its own, and a failure there ends the connection, never Northstar. Without an [address] it waits
 * for an iPhone that wants to pair. tools/phonetest has the same with more for its report.
 */
@SuppressLint("MissingPermission") // asked for before the start
internal class PhoneLink(
    private val context: Context, private var address: String?,
    private val onState: (LinkState) -> Unit, private val onPaired: (String) -> Unit,
    private val onNote: (PhoneNote) -> Unit, private val onGone: (Int) -> Unit, private val log: (String) -> Unit,
) {
    private val thread = HandlerThread("phone").apply { start() }
    private val handler = object : Handler(thread.looper) {
        override fun dispatchMessage(msg: Message) {
            try { super.dispatchMessage(msg) } catch (e: RuntimeException) {
                // E.g. a Bluetooth service that has just died
                log("failed: ${e.javaClass.simpleName}")
                if (!stopped) postDelayed({ again() }, 5_000)
            }
        }
    }
    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? = manager?.adapter

    private var state = LinkState.OFF
    private var gatt: BluetoothGatt? = null
    private var connected = false
    private var server: BluetoothGattServer? = null
    private var advertising: AdvertiseCallback? = null
    private var session: AncsSession? = null
    private var failures = 0
    private var listens = 0
    /** The subscription is being ended, to begin anew. */
    private var silencing = false
    private var stopped = false

    private val now get() = SystemClock.elapsedRealtime()
    private fun set(s: LinkState) { if (state != s) { state = s; log("state: $s"); onState(s) } }

    fun start() = handler.post {
        val f = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply { addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED) }
        // Exported: Bluetooth is a process of its own. Only Android itself can send these two.
        ContextCompat.registerReceiver(context, receiver, f, null, handler, ContextCompat.RECEIVER_EXPORTED)
        begin()
    }.let { }

    fun stop() {
        handler.post {
            stopped = true
            runCatching { context.unregisterReceiver(receiver) }
            end()
            set(LinkState.OFF)
            thread.quitSafely()
        }
    }

    private fun begin() {
        if (stopped) return
        if (adapter?.isEnabled != true) return set(LinkState.NO_BLUETOOTH)
        failures = 0
        val d = known()
        if (d == null && address != null) return set(LinkState.UNPAIRED)
        server = manager?.openGattServer(context, serverCallback) ?: null.also { log("no GATT server") }
        advertise()
        if (d != null) connect(d, patient = false) else set(LinkState.WAITING)
    }

    private fun end() {
        handler.removeCallbacksAndMessages(null)
        closeGatt()
        stopAdvertising()
        runCatching { server?.close() }
        server = null
    }

    /** The iPhone, if this tablet is still paired with it. */
    private fun known(): BluetoothDevice? = address?.let { a -> adapter?.bondedDevices?.find { it.address == a } }

    // ---- being found ----

    private fun advertise(withName: Boolean = true) {
        if (advertising != null) return
        val a = adapter?.bluetoothLeAdvertiser ?: return log("this device cannot advertise")
        val settings = AdvertiseSettings.Builder().setConnectable(true).setTimeout(0)
            .setAdvertiseMode(if (known() == null) AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY else AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).build()
        val data = AdvertiseData.Builder()
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) addServiceSolicitationUuid(ParcelUuid.fromString(Ancs.SERVICE)) }.build()
        val name = AdvertiseData.Builder().setIncludeDeviceName(withName).build()
        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(s: AdvertiseSettings) = log("can be found${if (withName) "" else ", without a name"}")
            override fun onStartFailure(code: Int) {
                handler.post {
                    log("advertising failed: $code")
                    if (advertising === this) advertising = null
                    // The name of the tablet may be too long for the packet
                    if (code == ADVERTISE_FAILED_DATA_TOO_LARGE && withName && !stopped) advertise(withName = false)
                }
            }
        }
        advertising = cb
        runCatching { a.startAdvertising(settings, data, name, cb) }.onFailure { log("advertising failed: ${it.message}"); advertising = null }
    }

    private fun stopAdvertising() {
        advertising?.let { runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(it) } }
        advertising = null
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            handler.post {
                if (stopped || newState != BluetoothProfile.STATE_CONNECTED || connected) return@post
                // Also reported for connections made by this app, and for other devices such as a remote
                val ours = known()
                if (ours != null && device.address != ours.address) return@post log("another device connected, left alone")
                if (ours == null && device.bondState == BluetoothDevice.BOND_BONDED && !device.looksLikeIphone()) return@post log("another paired device connected, left alone")
                handler.postDelayed({
                    if (!stopped && !connected) { log("the iPhone came by itself"); connect(device, patient = false) }
                }, 700)
            }
        }
    }

    // ---- connecting ----

    /** [patient] = Android connects whenever the iPhone comes into reach, else at once or not at all. */
    private fun connect(d: BluetoothDevice, patient: Boolean) {
        closeGatt()
        log("connecting${if (patient) " as soon as it is near" else ""}, ${if (d.bondState == BluetoothDevice.BOND_BONDED) "paired" else "not paired"}")
        set(if (patient) LinkState.WAITING else LinkState.CONNECTING)
        @Suppress("DEPRECATION") // its replacement needs Android 17
        gatt = d.connectGatt(context, patient, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler)
        if (gatt == null) return again()
        if (!patient) handler.postDelayed(connectLimit, 35_000)
    }

    private val connectLimit = Runnable { if (!connected) { log("no connection within 35 s"); again() } }
    private val stepLimit = Runnable { log("no progress in $state"); again() }

    /** The next step has to come within [ms]. */
    private fun expect(ms: Long) { handler.removeCallbacks(stepLimit); handler.postDelayed(stepLimit, ms) }
    private fun arrived() = handler.removeCallbacks(stepLimit)

    /** After a loss or a failure: a few quick tries, then patiently. */
    private fun again() {
        closeGatt()
        if (stopped || adapter?.isEnabled != true) return // the receiver tells when Bluetooth is back
        stopAdvertising()
        if (known() == null && address != null) return set(LinkState.UNPAIRED)
        advertise()
        set(LinkState.WAITING)
        if (known() == null) return
        failures++
        val patient = failures > 2
        handler.postDelayed({ if (gatt == null) known()?.let { connect(it, patient) } }, minOf(1_500L * failures, 30_000L))
    }

    private fun closeGatt() {
        for (r in listOf(connectLimit, stepLimit, tick, hearing, askAgain)) handler.removeCallbacks(r)
        connected = false
        silencing = false
        session = null
        gatt?.let { runCatching { it.disconnect() }; runCatching { it.close() } }
        gatt = null
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (stopped) return
            when (i.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0)) {
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> { log("Bluetooth off"); end(); set(LinkState.NO_BLUETOOTH) }
                    BluetoothAdapter.STATE_ON -> { log("Bluetooth on"); end(); begin() }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    @Suppress("DEPRECATION")
                    val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    val bond = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)
                    if (state == LinkState.UNPAIRED) { if (d?.address == address && bond == BluetoothDevice.BOND_BONDED) { log("paired again"); end(); begin() }; return }
                    // The pairing is removed while the iPhone is away
                    if (gatt == null && d != null && d.address == address && bond == BluetoothDevice.BOND_NONE) return again()
                    if (d?.address != gatt?.device?.address) return
                    when (bond) {
                        BluetoothDevice.BOND_BONDED -> if (connected && state == LinkState.PAIRING) { log("paired"); services() }
                        BluetoothDevice.BOND_NONE -> { log("pairing refused or removed"); again() }
                    }
                }
            }
        }
    }

    // ---- listening ----

    private fun services() {
        val g = gatt ?: return
        remember(g.device)
        set(LinkState.ASKING)
        expect(20_000)
        // Longer packets; the services follow in any case
        if (!g.requestMtu(247)) discover(g)
    }

    private fun discover(g: BluetoothGatt) { expect(20_000); if (!g.discoverServices()) log("service search did not start") }

    private fun remember(d: BluetoothDevice) {
        if (d.bondState != BluetoothDevice.BOND_BONDED || d.address == address) return
        address = d.address
        onPaired(d.address)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) return
            log("connection: state $newState, status $status")
            if (newState != BluetoothProfile.STATE_CONNECTED || status != BluetoothGatt.GATT_SUCCESS) return again()
            handler.removeCallbacks(connectLimit)
            connected = true
            stopAdvertising()
            if (g.device.bondState == BluetoothDevice.BOND_BONDED) return services()
            set(LinkState.PAIRING)
            expect(60_000)
            // First a look at what it is: Northstar's own connections to cameras and radios are reported as well
            if (g.device.bondState == BluetoothDevice.BOND_NONE && !g.discoverServices()) pair(g)
        }

        private fun pair(g: BluetoothGatt) { if (!g.device.createBond()) log("Android refused to pair") }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (g !== gatt) return
            log("packets of $mtu bytes")
            if (state == LinkState.ASKING && session == null) discover(g)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            if (state == LinkState.PAIRING) {
                if (g.services.any { it.uuid in OTHERS }) { log("a camera or a radio, left alone"); again() }
                else if (g.device.bondState == BluetoothDevice.BOND_NONE) pair(g)
                return
            }
            arrived()
            val s = g.getService(UUID.fromString(Ancs.SERVICE))
            log("services: ${g.services.size}, status $status, notifications ${if (s == null) "not among them" else "found"}")
            if (s == null) {
                set(LinkState.REFUSED)
                handler.postDelayed(askAgain, 15_000)
                return
            }
            listens = 0
            listen(g, Ancs.DATA)
        }

        override fun onServiceChanged(g: BluetoothGatt) {
            if (g !== gatt || !connected || state == LinkState.PAIRING) return
            log("the iPhone changed its services")
            session = null
            silencing = false
            handler.removeCallbacks(hearing)
            set(LinkState.ASKING)
            handler.removeCallbacks(askAgain)
            handler.postDelayed(askAgain, 500)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (g !== gatt) return
            arrived()
            val what = d.characteristic.uuid.toString()
            if (status != BluetoothGatt.GATT_SUCCESS) {
                log("the iPhone does not let this tablet listen (status $status)")
                set(LinkState.REFUSED)
                handler.postDelayed(askAgain, 15_000)
                return
            }
            if (silencing) { silencing = false; return listen(g, Ancs.DATA) }
            if (what == Ancs.DATA) return listen(g, Ancs.SOURCE)
            failures = 0
            set(LinkState.LISTENING)
            handler.removeCallbacks(tick); handler.postDelayed(tick, 1_000)
            handler.removeCallbacks(hearing); handler.postDelayed(hearing, 20_000)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { if (g === gatt) session?.onWritten(status, now) }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { if (g === gatt) came(c, value) }
        @Deprecated("Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && g === gatt) c.value?.let { came(c, it.clone()) }
        }
    }

    private fun came(c: BluetoothGattCharacteristic, value: ByteArray) {
        val s = session ?: return
        when (c.uuid.toString()) {
            Ancs.SOURCE -> s.onEvent(value, now)
            Ancs.DATA -> s.onData(value, now)
        }
    }

    /** First the answers, then the events: events may come at once. */
    private fun listen(g: BluetoothGatt, what: String) {
        val c = g.getService(UUID.fromString(Ancs.SERVICE))?.getCharacteristic(UUID.fromString(what))
        val d = c?.getDescriptor(CCCD)
        if (c == null || d == null) { log("part of the service is missing"); set(LinkState.REFUSED); return }
        if (what == Ancs.SOURCE) session = AncsSession(::ask, onNote, onGone, log)
        g.setCharacteristicNotification(c, true)
        expect(30_000)
        if (!write(g, d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)) log("subscribing did not start")
    }

    private fun write(g: BluetoothGatt, d: BluetoothGattDescriptor, v: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
        else @Suppress("DEPRECATION") run { d.value = v; g.writeDescriptor(d) }

    private fun ask(question: ByteArray) {
        val g = gatt ?: return
        val c = g.getService(UUID.fromString(Ancs.SERVICE))?.getCharacteristic(UUID.fromString(Ancs.CONTROL)) ?: return log("no way to ask")
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            g.writeCharacteristic(c, question, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        else @Suppress("DEPRECATION") run { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; c.value = question; g.writeCharacteristic(c) }
        if (!ok) log("question not sent") // given up after the time limit of the session
    }

    private val tick: Runnable = object : Runnable {
        override fun run() { session?.tick(now); handler.postDelayed(this, 1_000) }
    }

    /**
     * iOS asks its user whether this tablet may read notifications. Whoever subscribed before the answer is reported to hear nothing,
     * so subscribe anew until the first event. An iPhone without any notification is silent as well, hence not for ever.
     */
    private val hearing: Runnable = Runnable {
        val g = gatt ?: return@Runnable
        if (session?.heard != false || listens >= 6) return@Runnable
        listens++
        log("nothing heard yet, subscribing again ($listens)")
        // Off first: subscribing twice would change nothing
        val d = g.getService(UUID.fromString(Ancs.SERVICE))?.getCharacteristic(UUID.fromString(Ancs.SOURCE))?.getDescriptor(CCCD) ?: return@Runnable
        silencing = true
        expect(30_000)
        write(g, d, BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE)
    }

    private val askAgain: Runnable = Runnable { gatt?.let { if (connected) discover(it) } }

    private companion object {
        /** Cameras and LoRa nodes: never to be paired with by mistake. */
        val OTHERS = setOf(CameraProtocol.SERVICE_UUID, MeshProtocol.SERVICE_UUID, "0000fea6-0000-1000-8000-00805f9b34fb").map(UUID::fromString)
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
