package app.northstar.phonetest

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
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
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.northstar.core.phone.AncsSession
import app.northstar.core.phone.DemoPhone
import app.northstar.core.phone.PhoneBanner
import app.northstar.core.phone.PhoneCategory
import app.northstar.core.phone.PhoneNote

class PhoneTestApp : Application() {
    override fun onCreate() { super.onCreate(); Report.init(this); Phone.init(this) }
}

/** What the screen shows, and the figures for the report. Main thread only. */
@SuppressLint("StaticFieldLeak", "MissingPermission") // the application; permissions are asked for first
object Phone {
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val prefs get() = app.getSharedPreferences("phone", Context.MODE_PRIVATE)
    private val now get() = SystemClock.elapsedRealtime()

    var state by mutableStateOf(LinkState.OFF); private set
    var running by mutableStateOf(false); private set
    var way by mutableStateOf(Way.SEARCH); private set
    var banner by mutableStateOf<PhoneBanner.Shown?>(null); private set
    var message by mutableStateOf<String?>(null)
    var notes by mutableStateOf(""); private set
    /** The tester's answers, question to yes or no. */
    val answers = mutableStateMapOf<String, Boolean>()
    /** Kept: a ride is long, and Android may end the app before the report is sent. */
    fun answer(q: Int, yes: Boolean?) {
        if (yes == null) answers.remove(QUESTIONS[q]) else answers[QUESTIONS[q]] = yes
        prefs.edit().apply { if (yes == null) remove("answer$q") else putBoolean("answer$q", yes) }.apply()
    }
    fun note(text: String) { notes = text; prefs.edit().putString("notes", text).apply() }
    var hideText by mutableStateOf(false); private set
    /** This app is on the screen and shows the banner itself. */
    var inFront = false
    var overOthers by mutableStateOf(true); private set

    var searching by mutableStateOf(false); private set
    val found = mutableStateListOf<BluetoothDevice>()

    // Figures, without anything that was written
    var messages by mutableStateOf(0); private set
    var calls by mutableStateOf(0); private set
    var losses by mutableStateOf(0); private set
    /** Seconds from each loss until it listened again. */
    val returns = mutableStateListOf<Long>()
    private val apps = HashMap<String, Int>()
    private val counted = HashSet<Int>()
    /** Since [begin]: false = this way of pairing has not worked yet. */
    var everListened by mutableStateOf(false); private set
    private var listeningSince: Long? = null
    private var listenedMs = 0L
    private var lostAt: Long? = null

    private val board = PhoneBanner()
    private var link: PhoneLink? = null
    private var demo: AncsSession? = null
    private val demoPhone = DemoPhone()
    private var demoUid = 1

    val permissions = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE) +
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()

    /** Bluetooth is needed; without the notifications the app works, only not in front of others. */
    fun allowed(c: Context) = permissions.take(3).all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun init(context: Context) {
        app = context
        hideText = prefs.getBoolean("hideText", false)
        overOthers = prefs.getBoolean("overOthers", true)
        notes = prefs.getString("notes", null).orEmpty()
        for ((i, q) in QUESTIONS.withIndex()) if (prefs.contains("answer$i")) answers[q] = prefs.getBoolean("answer$i", false)
        way = Way.entries.find { it.name == prefs.getString("way", null) } ?: Way.SEARCH
    }

    fun choose(w: Way) { if (!running) { way = w; prefs.edit().putString("way", w.name).apply() } }
    fun hideText(on: Boolean) { hideText = on; prefs.edit().putBoolean("hideText", on).apply(); refresh() }
    fun overOthers(on: Boolean) { overOthers = on; prefs.edit().putBoolean("overOthers", on).apply(); if (!on) PhoneService.hide(app) }

    /** The iPhone from last time, if it is still paired. */
    val paired: Boolean get() = allowed(app) && savedDevice() != null
    private fun savedDevice(): BluetoothDevice? {
        val a = prefs.getString("address", null) ?: return null
        return runCatching { adapter?.bondedDevices?.find { it.address == a } }.getOrNull()
    }
    private val adapter get() = app.getSystemService(BluetoothManager::class.java).adapter

    // ---- first time ----

    private val searchReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            @Suppress("DEPRECATION")
            val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            when (i.action) {
                BluetoothDevice.ACTION_FOUND -> if (d != null) offer(d)
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> endSearch()
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (d != null && d.address == pairing?.address) when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)) {
                    BluetoothDevice.BOND_BONDED -> { Report.add("paired over classic Bluetooth"); pairing = null; message = null; begin(d.address) }
                    BluetoothDevice.BOND_NONE -> { Report.add("pairing over classic Bluetooth failed"); pairing = null; message = "The iPhone did not pair. Confirm on both devices, and try again." }
                }
            }
        }
    }
    private var receiving = false
    private var pairing by mutableStateOf<BluetoothDevice?>(null)
    val isPairing get() = pairing != null

    private fun offer(d: BluetoothDevice) {
        if (PhoneLink.looksLikeIphone(d) && found.none { it.address == d.address }) { found += d; Report.add("search: a phone, ${if (d.bondState == BluetoothDevice.BOND_BONDED) "paired" else "not paired"}") }
    }

    fun search() {
        val a = adapter
        if (a?.isEnabled != true) { message = "Switch on Bluetooth first."; return }
        if (!receiving) {
            val f = IntentFilter(BluetoothDevice.ACTION_FOUND).apply { addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED); addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED) }
            ContextCompat.registerReceiver(app, searchReceiver, f, ContextCompat.RECEIVER_EXPORTED)
            receiving = true
        }
        message = null
        found.clear()
        a.bondedDevices.forEach(::offer)
        searching = a.startDiscovery()
        if (!searching) message = "The search did not start. Switch Bluetooth off and on."
        main.removeCallbacks(searchLimit); main.postDelayed(searchLimit, 20_000)
    }

    private val searchLimit = Runnable { endSearch() }
    private fun endSearch() {
        main.removeCallbacks(searchLimit)
        if (!searching) return
        searching = false
        runCatching { adapter?.cancelDiscovery() }
        if (found.isEmpty()) message = "No phone found. Is the Bluetooth page open on the iPhone?"
    }

    fun pick(d: BluetoothDevice) {
        endSearch()
        if (d.bondState == BluetoothDevice.BOND_BONDED) return begin(d.address)
        pairing = d
        message = "Confirm the number on both devices."
        if (!d.createBond()) { pairing = null; message = "Android refused to pair. Switch Bluetooth off and on." }
    }

    // ---- running ----

    /** Called by the service only. */
    fun run() {
        if (link != null) return
        running = true
        everListened = false
        Report.add("==== begin, way: ${way.text}, ${if (savedDevice() != null) "paired before" else "not paired yet"}")
        link = PhoneLink(
            app, way, prefs.getString("address", null),
            onState = { main.post { changed(it) } }, onPaired = { a -> main.post { prefs.edit().putString("address", a).apply() } },
            onNote = { main.post { came(it) } }, onGone = { main.post { board.remove(it); refresh() } }, log = Report::add,
        ).also { it.start() }
    }

    fun halt() {
        link?.stop()
        link = null
        running = false
        changed(LinkState.OFF)
        lostAt = null // ended on purpose
    }

    /** [address] = the iPhone; null = wait until it comes, or the one from last time. */
    fun begin(address: String? = null) {
        if (address != null) prefs.edit().putString("address", address).apply()
        prefs.edit().putBoolean("on", true).apply()
        PhoneService.start(app)
    }

    fun end() { prefs.edit().putBoolean("on", false).apply(); halt(); PhoneService.stop(app) }
    val wanted get() = prefs.getBoolean("on", false)

    private fun changed(s: LinkState) {
        if (link == null && s != LinkState.OFF) return // a late word from a connection that was ended
        if (s == LinkState.LISTENING && listeningSince == null) {
            listeningSince = now
            lostAt?.let { returns += (now - it) / 1000; Report.add("back after ${(now - it) / 1000} s") }
            lostAt = null
            counted.clear() // the numbers begin anew with each connection
            everListened = true
        } else if (s != LinkState.LISTENING) listeningSince?.let {
            listenedMs += now - it
            listeningSince = null
            if (s != LinkState.OFF) { losses++; lostAt = now }
            board.clear()
            refresh()
        }
        state = s
        if (running) PhoneService.status(app, s)
    }

    private fun came(n: PhoneNote) {
        // A change, e.g. the caller's name coming later, is no new message
        if (counted.add(n.uid)) {
            if (n.call) calls++ else messages++
            apps.merge(n.app, 1, Int::plus)
        }
        board.add(n, now)
        refresh()
    }

    private val again = Runnable { refresh() }
    private fun refresh() {
        main.removeCallbacks(again)
        val b = board.at(now)
        if (b != banner) {
            banner = b
            if (b == null) PhoneService.hide(app) else if (overOthers && !inFront) PhoneService.show(app, b, textOf(b.note))
        }
        if (b != null) main.postDelayed(again, 250)
    }

    fun titleOf(n: PhoneNote) = n.title.ifEmpty { n.appName.ifEmpty { if (n.call) "Unknown caller" else "New message" } }
    fun textOf(n: PhoneNote) = if (n.call) "Incoming call" else if (hideText) "New message" else n.text

    // ---- demo ----

    /** Through the same code as a real iPhone, only without Bluetooth and not counted. */
    fun demo(call: Boolean, afterMs: Long = 0) {
        if (afterMs > 0) { main.postDelayed({ demo(call) }, afterMs); return }
        val s = demo ?: AncsSession(
            send = { q -> main.post { demo?.onWritten(0, now); demoPhone.answers(q)?.forEach { demo?.onData(it, now) } } },
            show = { board.add(it, now); refresh() }, gone = { board.remove(it); refresh() }, log = {},
        ).also { demo = it }
        val uid = -(demoUid++)
        if (call) {
            s.onEvent(demoPhone.added(uid, PhoneCategory.INCOMING_CALL, "com.apple.mobilephone", "Anna Example", "Incoming call"), now)
            main.postDelayed({ s.onEvent(demoPhone.removed(uid, PhoneCategory.INCOMING_CALL), now) }, 10_000)
        } else s.onEvent(demoPhone.added(uid, PhoneCategory.SOCIAL, "net.whatsapp.WhatsApp", "Anna Example", "We are at the fuel station, take your time. Coffee is on me."), now)
    }

    // ---- report ----

    val listenedSeconds get() = (listenedMs + (listeningSince?.let { now - it } ?: 0)) / 1000

    fun summary() = buildString {
        appendLine("Northstar Phone Test ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Way: ${way.text}; now: ${state.text}")
        appendLine("Listened for $listenedSeconds s, $messages messages, $calls calls, lost $losses times, back after ${returns.joinToString { "$it s" }.ifEmpty { "–" }}")
        appendLine("Apps: ${apps.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" }.ifEmpty { "–" }}")
        for (q in QUESTIONS) appendLine("$q ${when (answers[q]) { true -> "yes"; false -> "no"; null -> "–" }}")
        appendLine("Notes: ${notes.ifBlank { "–" }}")
    }

    fun clear() { Report.clear(); messages = 0; calls = 0; losses = 0; returns.clear(); apps.clear(); QUESTIONS.indices.forEach { answer(it, null) }; note(""); listenedMs = 0; listeningSince = listeningSince?.let { now } }

    val QUESTIONS = listOf(
        "Did messages appear within a few seconds?",
        "Did a call appear, and go when it stopped ringing?",
        "Did it come back by itself after 10 minutes out of reach?",
        "Did the banner show in front of Northstar?",
        "Did the remote, OBD2 and camera keep working?",
    )
}
