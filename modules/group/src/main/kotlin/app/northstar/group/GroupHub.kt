package app.northstar.group

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import app.northstar.core.GeoPoint
import app.northstar.core.mesh.ChannelLink
import app.northstar.core.mesh.ChannelRole
import app.northstar.core.mesh.GroupAlert
import app.northstar.core.mesh.GroupChannel
import app.northstar.core.mesh.HelpMessage
import app.northstar.core.mesh.LoraSettings
import app.northstar.core.mesh.MeshChannel
import app.northstar.core.mesh.MeshChannels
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
import app.northstar.core.mesh.forRadio
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.LastFix
import app.northstar.core.destination
import app.northstar.module.settingsPrefs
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

/** Writing a group to the node: [warning] = the radio settings differ from the group's (they won't hear each other). */
internal sealed interface GroupWork {
    data object Idle : GroupWork
    data class Writing(val name: String, val warning: String?) : GroupWork
    data class Done(val name: String, val warning: String?) : GroupWork
    data class Failed(val reason: String) : GroupWork
}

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
    /** The last position measured, also from before a restart ([app.northstar.module.ModuleHost.lastFix]). */
    @Volatile var lastFix: () -> LastFix? = { null }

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
    /** Which position went out with a call for help, in words. */
    val sentPlace = MutableStateFlow<String?>(null)

    val nodeMac: String? get() = prefs.getString(KEY_NODE, null)
    val nodeName: String? get() = prefs.getString(KEY_NODE_NAME, null)

    // Application context only – no leak
    @android.annotation.SuppressLint("StaticFieldLeak")
    private var appContext: Context? = null

    fun start(context: Context) {
        appContext = context.applicationContext
        prefs = context.settingsPrefs("group")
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

    fun connect(context: Context) {
        _channels.value = emptyList(); _channelsKnown.value = false; _lora.value = null
        if (::prefs.isInitialized) updateGroup()
        MeshLink.start(context, nodeMac, ::onFrame)
    }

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
        when (e) {
            is MeshEvent.Channel -> { onChannel(e.channel); return }
            is MeshEvent.Lora -> { _lora.value = e.settings; return }
            is MeshEvent.ConfigComplete -> { _channelsKnown.value = true; checkGroupWrite() }
            else -> {}
        }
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
            if (MeshLink.send(MeshProtocol.position(p, fix.altitudeM, now / 1000, sendChannel))) schedule.sent(p, now)
        }
    }

    /** When a meeting point was not sent because the own position is not known right now (wall clock, ms). */
    val meetingWithoutGps = MutableStateFlow(0L)

    /**
     * Sends a quick message (and for a meeting point the shared marker); false without a connection. A meeting point "here"
     * needs to know where that is: without a current position nothing goes out. A call for help always goes out, with the last
     * position measured and its age.
     */
    fun sendQuick(s: QuickStatus): Boolean {
        val fix = me
        val now = System.currentTimeMillis()
        if (s == QuickStatus.MEET && !_demo.value && fix?.forRadio(SystemClock.elapsedRealtime()) == null) {
            meetingWithoutGps.value = now
            Log.i("Group", "meeting point not sent: no current position")
            return false
        }
        var place: String? = null
        var ok = if (s == QuickStatus.HELP) {
            val last = lastFix()
            val elapsed = SystemClock.elapsedRealtime()
            val current = last?.current(elapsed) == true
            val age = last?.ageMs(now, elapsed)
            place = when {
                last == null -> "without a position, none is known"
                current -> "with your position"
                else -> "with your last position, " + (age?.let { "${LastFix.ageText(it)} old" } ?: "age unknown")
            }
            MeshLink.send(MeshProtocol.text(HelpMessage.text(last, current, age), sendChannel)).also {
                // The map of riders whose Northstar doesn't read the place from the text. Only a current one: it counts as that
                if (it && last != null && current) {
                    val p = GeoPoint(last.lat, last.lon)
                    if (MeshLink.send(MeshProtocol.position(p, last.altitudeM, now / 1000, sendChannel))) schedule.sent(p, now)
                }
            }
        } else MeshLink.send(MeshProtocol.text(s.message(), sendChannel))
        if (s == QuickStatus.MEET && fix != null) {
            val p = GeoPoint(fix.lat, fix.lon)
            val id = Random.nextInt(1, Int.MAX_VALUE)
            val expire = now + MEETING_MS
            // Demo riders: a simulated or old place stays on this screen
            if (ok && fix.forRadio(SystemClock.elapsedRealtime()) != null) ok = MeshLink.send(MeshProtocol.waypoint(id, p, "Meeting point", nodeName ?: "Northstar", expire / 1000, sendChannel))
            if (ok || _demo.value) { synchronized(ride) { ride.addOwnMeeting(id, p, "Meeting point", expire) }; refresh() }
        }
        if (_demo.value) ok = true
        Log.i("Group", "quick message ${s.tag}: ${if (ok) "sent" else "not connected"}${if (fix == null) ", no position" else ""}")
        if (ok) { sentPlace.value = place; sent.value = s to now }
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
            val p = fix?.forRadio(SystemClock.elapsedRealtime()) // else the question goes out without a position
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

    // ---- the group (a channel on the node; see core MeshChannels) ----

    private val _channels = MutableStateFlow<List<MeshChannel>>(emptyList())
    /** The own node's channel slots, as it reported them. */
    val channels: StateFlow<List<MeshChannel>> = _channels
    private val _channelsKnown = MutableStateFlow(false)
    /** The node sent its whole config (channels included) since connecting: slots can be chosen. */
    val channelsKnown: StateFlow<Boolean> = _channelsKnown
    private val _lora = MutableStateFlow<LoraSettings?>(null)
    /** The own node's radio settings (region, preset), if it sent them. */
    val lora: StateFlow<LoraSettings?> = _lora
    private val _group = MutableStateFlow<MeshChannel?>(null)
    /** The group channel on the node (found by the stored group name), null without a group. */
    val group: StateFlow<MeshChannel?> = _group
    private val _groupWork = MutableStateFlow<GroupWork>(GroupWork.Idle)
    /** A group being written to the node, and how it went. */
    val groupWork: StateFlow<GroupWork> = _groupWork

    /** Positions, quick messages and meeting points go on the group channel if there is one, else on the primary channel. */
    private val sendChannel: Int get() = _group.value?.index ?: 0

    private fun onChannel(c: MeshChannel) {
        _channels.value = (_channels.value.filter { it.index != c.index } + c).sortedBy { it.index }
        updateGroup()
        checkGroupWrite()
    }

    private fun updateGroup() {
        _group.value = MeshChannels.find(_channels.value, prefs.getString(KEY_GROUP, null))
    }

    /** Can a group be written now? Null if yes, else why not (for the page). */
    fun groupBlocker(): String? = when {
        _demo.value -> null
        MeshLink.state.value.status != LinkStatus.CONNECTED -> "Connect your node first"
        !_channelsKnown.value -> "Reading the node's channels …"
        synchronized(ride) { ride.myNum } == null -> "Reading the node …"
        else -> null
    }

    /** Creates a new group called [name] on the own node; the link for the others comes with [shareLink]. */
    fun createGroup(name: String) {
        val g = MeshChannels.newGroup(name, _lora.value) ?: run { _groupWork.value = GroupWork.Failed("Give the group a name (letters and digits)"); return }
        write(g)
    }

    /** Joins the group of a scanned or pasted link. */
    fun join(link: String) {
        val g = ChannelLink.parse(link) ?: run { _groupWork.value = GroupWork.Failed("This is no group link – it needs a channel with a name and its own key"); return }
        write(g)
    }

    /** The group of a link without joining it (to show what the rider is about to join). */
    fun peek(link: String): GroupChannel? = ChannelLink.parse(link)

    /** A channel already on the node (set up in the Meshtastic app) becomes the group. */
    fun useChannel(c: MeshChannel) {
        prefs.edit { putString(KEY_GROUP, c.name) }
        updateGroup()
    }

    /** Leaves the group: the channel slot on the node is cleared (the node's other channels stay). */
    fun leaveGroup() {
        val c = _group.value
        if (c != null && c.role == ChannelRole.SECONDARY) {
            if (_demo.value) onChannel(MeshChannel(c.index, ChannelRole.DISABLED, "", ByteArray(0)))
            else synchronized(ride) { ride.myNum }?.let { MeshLink.send(MeshProtocol.setChannel(it, c.index, null)); requestConfig() }
        }
        prefs.edit { remove(KEY_GROUP) }
        updateGroup()
        _groupWork.value = GroupWork.Idle
    }

    /** The link (and QR code) for the current group, with the own radio settings. */
    fun shareLink(): String? = _group.value?.let { ChannelLink.of(GroupChannel(it.name, it.psk, _lora.value)) }

    private var pending: GroupChannel? = null
    private var pendingJob: Job? = null

    private fun write(g: GroupChannel) {
        groupBlocker()?.let { _groupWork.value = GroupWork.Failed(it); return }
        // Already on the node (own QR code scanned, set up in the Meshtastic app): nothing to write. It can be the
        // primary channel, which setChannel refuses to write.
        if (MeshChannels.holds(_channels.value, g)) {
            pending = null; pendingJob?.cancel()
            prefs.edit { putString(KEY_GROUP, g.name) }
            updateGroup()
            _groupWork.value = GroupWork.Done(g.name, compatibleWith(g))
            return
        }
        val slot = MeshChannels.slotFor(_channels.value, g)
            ?: run { _groupWork.value = GroupWork.Failed("All 8 channels of your node are in use – remove one in the Meshtastic app"); return }
        prefs.edit { putString(KEY_GROUP, g.name) }
        pending = g
        _groupWork.value = GroupWork.Writing(g.name, compatibleWith(g))
        if (_demo.value) {
            scope.launch { delay(800); onChannel(MeshChannel(slot, ChannelRole.SECONDARY, g.name, g.psk)) }
        } else {
            val num = synchronized(ride) { ride.myNum } ?: return
            if (!MeshLink.send(MeshProtocol.setChannel(num, slot, g))) { _groupWork.value = GroupWork.Failed("The node is not connected"); return }
            // The node answers the config request with all channels: the group shows up there once it is written
            requestConfig()
        }
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(WRITE_TIMEOUT_MS)
            if (pending === g) { pending = null; _groupWork.value = GroupWork.Failed("Your node did not take the group – try again, or set the channel up in the Meshtastic app") }
        }
    }

    private fun checkGroupWrite() {
        val g = pending ?: return
        if (MeshChannels.holds(_channels.value, g)) {
            pending = null; pendingJob?.cancel()
            _groupWork.value = GroupWork.Done(g.name, compatibleWith(g))
        }
    }

    /** Null if the link carries no radio settings or they match the own node's; else a warning. */
    private fun compatibleWith(g: GroupChannel): String? {
        val theirs = g.lora ?: return null
        val mine = _lora.value ?: return null
        if (theirs.compatible(mine)) return null
        return "Other radio settings than the group (${theirs.regionName}, ${theirs.presetName} – yours: ${mine.regionName}, ${mine.presetName}). " +
            "Set the same region and preset in the Meshtastic app, else you won't hear each other."
    }

    private fun requestConfig() {
        _channelsKnown.value = false
        MeshLink.send(MeshProtocol.wantConfig(Random.nextInt(1, Int.MAX_VALUE)))
    }

    fun clearGroupWork() { _groupWork.value = GroupWork.Idle }

    // ---- demo (debug builds: test map and banners without radios) ----

    /** Simulated riders around the own position: one fresh and moving, one stale, one that sends a breakdown. */
    fun setDemo(on: Boolean) {
        demoJob?.cancel(); demoJob = null
        _demo.value = on
        if (!on) {
            // the simulated node's channels go with the demo
            if (MeshLink.state.value.status != LinkStatus.CONNECTED) { _channels.value = emptyList(); _lora.value = null; updateGroup() }
            return
        }
        // A node with the public default channel and one free slot after another (group setup without a radio)
        if (MeshLink.state.value.status != LinkStatus.CONNECTED) {
            _channels.value = listOf(MeshChannel(0, ChannelRole.PRIMARY, "", byteArrayOf(1))) +
                (1 until MeshChannels.SLOTS).map { MeshChannel(it, ChannelRole.DISABLED, "", ByteArray(0)) }
            _lora.value = LoraSettings.parse(MeshFrames.loraConfig())
            prefs.getString(KEY_GROUP, null)?.let { name ->
                // the demo node "keeps" the group of an earlier test only in this run
                if (MeshChannels.find(_channels.value, name) == null) prefs.edit { remove(KEY_GROUP) }
            }
            updateGroup()
        }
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
    /** Name of the group channel on the node (the key stays on the node only). */
    private const val KEY_GROUP = "groupName"
    private const val WRITE_TIMEOUT_MS = 15_000L
    const val DEFAULT_INTERVAL_S = 60
    private const val ALERT_MS = 12_000L
    private const val SEARCH_MS = 60_000L
    private const val MEETING_MS = 3 * 3600_000L
}
