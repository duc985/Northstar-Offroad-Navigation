package app.northstar.group

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import app.northstar.core.GeoPoint
import app.northstar.core.mesh.GroupAlert
import app.northstar.core.mesh.GroupMember
import app.northstar.core.mesh.GroupMembers
import app.northstar.core.mesh.GroupRide
import app.northstar.core.mesh.MeetingPoint
import app.northstar.core.mesh.MeshEvent
import app.northstar.core.mesh.MeshFrames
import app.northstar.core.mesh.MeshProtocol
import app.northstar.core.mesh.PositionSchedule
import app.northstar.core.mesh.QuickStatus
import app.northstar.core.mesh.RiderView
import app.northstar.core.mesh.RiderViews
import app.northstar.core.nav.GpsFix
import app.northstar.core.destination
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * State of the group ride for map and pages: other riders (as [RiderView], refreshed every few seconds so the ages
 * count up), meeting points, the current alert, settings (stored in prefs "group", part of the settings backup).
 */
internal object GroupHub {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ticker: Job? = null
    private var demoJob: Job? = null
    private lateinit var prefs: SharedPreferences

    private val ride = GroupRide()
    private val schedule = PositionSchedule()
    @Volatile private var me: GpsFix? = null
    @Volatile var redraw: () -> Unit = {}

    private val _riders = MutableStateFlow<List<RiderView>>(emptyList())
    /** Riders to show (filter applied), members first, then nearest. */
    val riders: StateFlow<List<RiderView>> = _riders
    private val _all = MutableStateFlow<List<RiderView>>(emptyList())
    /** All nodes heard, for the list on the module page. */
    val all: StateFlow<List<RiderView>> = _all
    private val _meetings = MutableStateFlow<List<MeetingPoint>>(emptyList())
    val meetings: StateFlow<List<MeetingPoint>> = _meetings
    private val _alert = MutableStateFlow<GroupAlert?>(null)
    val alert: StateFlow<GroupAlert?> = _alert

    private val _members = MutableStateFlow<List<GroupMember>>(emptyList())
    val members: StateFlow<List<GroupMember>> = _members
    private val _onlyGroup = MutableStateFlow(false)
    val onlyGroup: StateFlow<Boolean> = _onlyGroup
    private val _hidden = MutableStateFlow(false)
    /** Riders hidden on the map (the rider is alone or reads a tricky passage). */
    val hidden: StateFlow<Boolean> = _hidden
    private val _intervalS = MutableStateFlow(DEFAULT_INTERVAL_S)
    val intervalS: StateFlow<Int> = _intervalS
    private val _demo = MutableStateFlow(false)
    val demo: StateFlow<Boolean> = _demo
    /** The Bluetooth permission was asked for in this run (the page sits in the settings: don't ask on every visit). */
    var permissionAsked = false
    /** The quick-message row on the map is open. */
    val quickOpen = MutableStateFlow(false)
    /** Last quick message sent, for a short confirmation. */
    val sent = MutableStateFlow<Pair<QuickStatus, Long>?>(null)

    val nodeMac: String? get() = prefs.getString(KEY_NODE, null)
    val nodeName: String? get() = prefs.getString(KEY_NODE_NAME, null)

    // Application context only – no leak
    @android.annotation.SuppressLint("StaticFieldLeak")
    private var appContext: Context? = null

    fun start(context: Context) {
        appContext = context.applicationContext
        prefs = context.getSharedPreferences("group", Context.MODE_PRIVATE)
        _members.value = GroupMembers.decode(prefs.getString(KEY_MEMBERS, null))
        _onlyGroup.value = prefs.getBoolean(KEY_ONLY_GROUP, false)
        _hidden.value = prefs.getBoolean(KEY_HIDDEN, false)
        _intervalS.value = prefs.getInt(KEY_INTERVAL, DEFAULT_INTERVAL_S).coerceIn(30, 600)
        schedule.intervalMs = _intervalS.value * 1000L
        connect(context)
        ticker?.cancel()
        ticker = scope.launch { while (isActive) { refresh(); delay(5_000) } }
    }

    fun stop() {
        ticker?.cancel(); ticker = null
        demoJob?.cancel(); demoJob = null; _demo.value = false
        appContext?.let { MeshLink.stopScan(it) }
        MeshLink.stop()
        quickOpen.value = false
        _alert.value = null
    }

    fun connect(context: Context) = MeshLink.start(context, nodeMac, ::onFrame)

    fun chooseNode(context: Context, node: FoundNode) {
        prefs.edit { putString(KEY_NODE, node.mac); putString(KEY_NODE_NAME, node.name) }
        MeshLink.stopScan(context)
        connect(context)
    }

    /** The own node is no longer used (another one is chosen with a new search). */
    fun forgetOwnNode(context: Context) {
        prefs.edit { remove(KEY_NODE); remove(KEY_NODE_NAME) }
        connect(context)
    }

    private fun onFrame(bytes: ByteArray) {
        val e = MeshProtocol.decodeFromRadio(bytes) ?: return
        take(e)
    }

    private fun take(e: MeshEvent) {
        val (alert, count) = synchronized(ride) { ride.onEvent(e) to ride.riders().size }
        if (e is MeshEvent.ConfigComplete) Log.i("Group", "node list complete: $count nodes")
        // "Only group members": texts of strangers on the channel (e.g. the public default channel) don't pop up either
        if (alert != null && (!_onlyGroup.value || _members.value.any { it.num == alert.fromNum })) showAlert(alert)
        refresh()
    }

    private fun showAlert(a: GroupAlert) {
        _alert.value = a
        if (!a.sticky) scope.launch { delay(ALERT_MS); if (_alert.value === a) _alert.value = null }
    }

    fun dismissAlert() { _alert.value = null }

    /** Every GPS fix: own position for distances, and out over the radio when it is due. */
    fun onFix(fix: GpsFix) {
        me = fix
        val p = GeoPoint(fix.lat, fix.lon)
        val now = System.currentTimeMillis()
        if (!fix.simulated && MeshLink.state.value.status == LinkStatus.CONNECTED && schedule.due(p, now)) {
            if (MeshLink.send(MeshProtocol.position(p, fix.altitudeM, now / 1000))) schedule.sent(p, now)
        }
    }

    /** Sends a quick message (and for a meeting point the shared marker); false without a connection. */
    fun sendQuick(s: QuickStatus): Boolean {
        val fix = me
        val now = System.currentTimeMillis()
        var ok = MeshLink.send(MeshProtocol.text(s.message()))
        if (s == QuickStatus.MEET && fix != null) {
            val p = GeoPoint(fix.lat, fix.lon)
            val id = Random.nextInt(1, Int.MAX_VALUE)
            val expire = now + MEETING_MS
            if (ok) ok = MeshLink.send(MeshProtocol.waypoint(id, p, "Meeting point", nodeName ?: "Northstar", expire / 1000))
            if (ok || _demo.value) { synchronized(ride) { ride.addOwnMeeting(id, p, "Meeting point", expire) }; refresh() }
        }
        if (_demo.value) ok = true
        Log.i("Group", "quick message ${s.tag}: ${if (ok) "sent" else "not connected"}${if (fix == null) ", no position" else ""}")
        if (ok) sent.value = s to now
        return ok
    }

    private val _searchingUntil = MutableStateFlow(0L)
    /** While a search for LoRa users nearby runs (answers come within a minute or so): its end, else 0. */
    val searchingUntil: StateFlow<Long> = _searchingUntil

    /**
     * Asks every node in range to answer (position, and the name if the own node's name is known). Answers show up in
     * [all] like any other packet. False without a connection to the own node.
     */
    fun searchNearby(): Boolean {
        val now = System.currentTimeMillis()
        if (_demo.value) {
            _searchingUntil.value = now + SEARCH_MS
            scope.launch {
                delay(3_000)
                val here = me?.let { GeoPoint(it.lat, it.lon) } ?: GeoPoint(51.6538, 5.3215)
                MeshProtocol.decodeFromRadio(MeshFrames.nodeInfo(0x2b7c7c21, "Jonas KTM", "JON", destination(here, 130.0, 1800.0), 71, System.currentTimeMillis() / 1000))?.let { take(it) }
            }
        } else {
            val fix = me
            val p = fix?.let { GeoPoint(it.lat, it.lon) }
            if (!MeshLink.send(MeshProtocol.requestPositions(p, fix?.altitudeM, now / 1000))) return false
            val (num, user) = synchronized(ride) { ride.myNum to ride.myUser }
            if (num != null && user != null) MeshLink.send(MeshProtocol.requestNodeInfo(num, user))
            if (p != null) schedule.sent(p, now)
            _searchingUntil.value = now + SEARCH_MS
        }
        scope.launch { delay(SEARCH_MS); if (System.currentTimeMillis() >= _searchingUntil.value) _searchingUntil.value = 0L }
        return true
    }

    fun removeMeeting(id: Int) { synchronized(ride) { ride.removeMeeting(id) }; refresh() }

    fun refresh() {
        val now = System.currentTimeMillis()
        val p = me?.let { GeoPoint(it.lat, it.lon) }
        val (list, meetings) = synchronized(ride) { ride.riders() to ride.meetingPoints() }
        _all.value = RiderViews.of(list, _members.value, p, false, now)
        _riders.value = if (_onlyGroup.value) _all.value.filter { it.member != null } else _all.value
        _meetings.value = meetings
        redraw()
    }

    // ---- settings ----

    fun saveMember(m: GroupMember) {
        val clean = m.copy(name = GroupMembers.sanitizeName(m.name))
        _members.value = (_members.value.filter { it.num != m.num } + clean)
        prefs.edit { putString(KEY_MEMBERS, GroupMembers.encode(_members.value)) }
        refresh()
    }

    fun removeMember(num: Int) {
        _members.value = _members.value.filter { it.num != num }
        prefs.edit { putString(KEY_MEMBERS, GroupMembers.encode(_members.value)) }
        refresh()
    }

    fun forgetNode(num: Int) { synchronized(ride) { ride.forget(num) }; refresh() }

    fun setOnlyGroup(on: Boolean) { _onlyGroup.value = on; prefs.edit { putBoolean(KEY_ONLY_GROUP, on) }; refresh() }

    fun setHidden(on: Boolean) { _hidden.value = on; prefs.edit { putBoolean(KEY_HIDDEN, on) }; redraw() }

    fun setInterval(s: Int) {
        _intervalS.value = s; schedule.intervalMs = s * 1000L
        prefs.edit { putInt(KEY_INTERVAL, s) }
    }

    // ---- demo (debug builds: test map and banners without radios) ----

    /** Simulated riders around the own position: one fresh and moving, one stale, one that sends a breakdown. */
    fun setDemo(on: Boolean) {
        demoJob?.cancel(); demoJob = null
        _demo.value = on
        if (!on) return
        demoJob = scope.launch {
            val base = me?.let { GeoPoint(it.lat, it.lon) } ?: GeoPoint(51.6538, 5.3215)
            fun frame(b: ByteArray) = MeshProtocol.decodeFromRadio(b)?.let { take(it) }
            val now = System.currentTimeMillis() / 1000
            frame(MeshFrames.nodeInfo(0x1a2b3c01, "Markus", "MRK", destination(base, 40.0, 900.0), 82, now))
            frame(MeshFrames.nodeInfo(0x1a2b3c02, "Tom", "TOM", destination(base, 200.0, 2400.0), 64, now - 300))
            frame(MeshFrames.nodeInfo(0x5e6fa3f9, "", "", destination(base, 300.0, 600.0), null, now))
            var step = 0
            while (isActive) {
                delay(4_000)
                val here = me?.let { GeoPoint(it.lat, it.lon) } ?: base
                frame(MeshFrames.positionPacket(0x1a2b3c01, destination(here, 40.0 + step * 3, 700.0 + (step % 10) * 60)))
                if (step == 3) frame(MeshFrames.textPacket(0x5e6fa3f9, QuickStatus.BREAK.message()))
                if (step == 8) frame(MeshFrames.textPacket(0x1a2b3c02, QuickStatus.HELP.message()))
                if (step == 12) frame(MeshFrames.waypointPacket(0x1a2b3c01, 77, destination(here, 90.0, 1500.0), "Meeting point"))
                step++
            }
        }
    }

    private const val KEY_NODE = "node"
    private const val KEY_NODE_NAME = "nodeName"
    private const val KEY_MEMBERS = "members"
    private const val KEY_ONLY_GROUP = "onlyGroup"
    private const val KEY_HIDDEN = "hidden"
    private const val KEY_INTERVAL = "intervalS"
    const val DEFAULT_INTERVAL_S = 60
    private const val ALERT_MS = 12_000L
    private const val SEARCH_MS = 60_000L
    private const val MEETING_MS = 3 * 3600_000L
}
