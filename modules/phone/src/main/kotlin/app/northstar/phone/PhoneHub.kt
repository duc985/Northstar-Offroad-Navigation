package app.northstar.phone

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import app.northstar.core.phone.AncsSession
import app.northstar.core.phone.DemoPhone
import app.northstar.core.phone.PhoneApps
import app.northstar.core.phone.PhoneBanner
import app.northstar.core.phone.PhoneCategory
import app.northstar.core.phone.PhoneNote
import app.northstar.module.settingsPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The paired iPhone, what of it is shown and for how long. Everything here runs on the main thread; the connection has a thread
 * of its own ([PhoneLink]). Names and texts stay in memory only, for as long as they are shown.
 */
@SuppressLint("StaticFieldLeak") // application context
internal object PhoneHub {
    private const val TAG = "NorthstarPhone"
    private val main = Handler(Looper.getMainLooper())
    private val now get() = SystemClock.elapsedRealtime()
    private var context: Context? = null

    private val _state = MutableStateFlow(LinkState.OFF)
    val state: StateFlow<LinkState> = _state
    private val _address = MutableStateFlow<String?>(null)
    /** The iPhone this tablet belongs to; null = none yet. */
    val address: StateFlow<String?> = _address
    private val _banner = MutableStateFlow<PhoneBanner.Shown?>(null)
    val banner: StateFlow<PhoneBanner.Shown?> = _banner
    private val _apps = MutableStateFlow(PhoneApps())
    val apps: StateFlow<PhoneApps> = _apps
    private val _tried = MutableStateFlow(false)
    /** This iPhone has sent something before. Until then nobody knows if iOS really shares: a refusal looks like a quiet day. */
    val tried: StateFlow<Boolean> = _tried
    val hideText = MutableStateFlow(false)
    val calls = MutableStateFlow(true)

    private val board = PhoneBanner()
    private var link: PhoneLink? = null

    // ---- life ----

    fun start(c: Context) {
        context = c
        val p = settings(c)
        hideText.value = p.getBoolean("hideText", false)
        calls.value = p.getBoolean("calls", true)
        _apps.value = PhoneApps.read(p.getString("apps", null))
        _address.value = device(c).getString("address", null)
        _tried.value = device(c).getBoolean("tried", false)
        connect()
    }

    fun stop() {
        PhonePairing.cancel()
        disconnect()
        context = null
    }

    /** Listens to the known iPhone, as soon as Bluetooth is allowed. */
    fun connect() {
        val c = context ?: return
        if (link == null && _address.value != null && PhonePairing.allowed(c)) open(c, _address.value)
    }

    /** Waits for an iPhone that picks this tablet in its Bluetooth settings. */
    fun waitForNew() {
        val c = context ?: return
        disconnect()
        open(c, null)
    }

    private fun open(c: Context, address: String?) {
        var own: PhoneLink? = null
        /** On the main thread, and only as long as this connection is the current one. */
        fun later(what: () -> Unit) { main.post { if (link === own) what() } }
        own = PhoneLink(
            c, address,
            onState = { s -> later { changed(s) } },
            onPaired = { a -> later { keep(a); PhonePairing.cancel() } },
            onNote = { n -> later { heard(); came(n) } }, onGone = { uid -> later { board.remove(uid); refresh() } },
            log = { Log.i(TAG, it) },
        )
        link = own
        own.start()
    }

    fun disconnect() {
        link?.stop()
        link = null
        changed(LinkState.OFF)
    }

    private fun keep(address: String) {
        if (address == _address.value) return
        _address.value = address
        _tried.value = false
        context?.let { device(it).edit { putString("address", address).remove("tried") } }
    }

    private fun heard() {
        if (_tried.value) return
        _tried.value = true
        context?.let { device(it).edit { putBoolean("tried", true) } }
    }

    /** The iPhone was paired with this tablet. */
    fun use(address: String) { disconnect(); keep(address); connect() }

    /** Forgets the iPhone; the pairing itself stays in Android's settings. */
    fun forget() {
        disconnect()
        _address.value = null
        _tried.value = false
        context?.let { device(it).edit { remove("address").remove("tried") } }
    }

    // ---- settings ----

    private fun settings(c: Context): SharedPreferences = c.settingsPrefs("phone")

    /** Belongs to this tablet: not in the settings file. */
    private fun device(c: Context): SharedPreferences = c.getSharedPreferences("phoneDevice", Context.MODE_PRIVATE)

    fun setHideText(on: Boolean) { hideText.value = on; context?.let { settings(it).edit { putBoolean("hideText", on) } } }
    fun setCalls(on: Boolean) {
        calls.value = on
        context?.let { settings(it).edit { putBoolean("calls", on) } }
    }
    fun setApp(id: String, on: Boolean) = save(_apps.value.set(id, on))
    private fun save(a: PhoneApps) { _apps.value = a; context?.let { settings(it).edit { putString("apps", a.write()) } } }

    // ---- what is shown ----

    private fun changed(s: LinkState) {
        // Nobody would report the end of a call any more
        if (_state.value == LinkState.LISTENING && s != LinkState.LISTENING) { board.clear(); refresh() }
        _state.value = s
    }

    private fun came(n: PhoneNote) {
        val a = _apps.value.seen(n)
        if (a !== _apps.value) save(a)
        if (if (n.call) !calls.value else !a.shows(n)) return
        board.add(n, now)
        refresh()
    }

    /** The rider tapped it away. */
    fun hide() { board.hide(); refresh() }

    private val again = Runnable { refresh() }
    private fun refresh() {
        main.removeCallbacks(again)
        _banner.value = board.at(now)
        if (_banner.value != null) main.postDelayed(again, 250)
    }

    // ---- demo (debug build) ----

    private val demoPhone = DemoPhone()
    private var demoUid = 1
    private var demo: AncsSession? = null

    /** Goes the same way as what a real iPhone sends, only without Bluetooth. */
    fun demo(call: Boolean) {
        val s = demo ?: AncsSession(
            send = { q -> main.post { demo?.onWritten(0, now); demoPhone.answers(q)?.forEach { demo?.onData(it, now) } } },
            show = ::came, gone = { board.remove(it); refresh() }, log = {},
        ).also { demo = it }
        val uid = -(demoUid++)
        if (call) {
            s.onEvent(demoPhone.added(uid, PhoneCategory.INCOMING_CALL, "com.apple.mobilephone", "Anna Example", "Incoming call"), now)
            main.postDelayed({ s.onEvent(demoPhone.removed(uid, PhoneCategory.INCOMING_CALL), now) }, 10_000)
        } else s.onEvent(demoPhone.added(uid, PhoneCategory.SOCIAL, "net.whatsapp.WhatsApp", "Anna Example", "We are at the fuel station, take your time. Coffee is on me."), now)
    }
}
