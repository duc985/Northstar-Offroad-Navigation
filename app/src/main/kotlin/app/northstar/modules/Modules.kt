package app.northstar.modules

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import app.northstar.BuildConfig
import app.northstar.core.gpx.Track
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.NavState
import app.northstar.core.ridelog.RideLogFormat
import app.northstar.gpx.GpxRepository
import app.northstar.location.LastPosition
import app.northstar.location.LocationHub
import app.northstar.location.NavService
import app.northstar.location.Navigation
import app.northstar.location.RideReplay
import app.northstar.module.FrameStats
import app.northstar.module.NorthstarModule
import app.northstar.module.MapButton
import app.northstar.module.MapCompanion
import app.northstar.module.MapNote
import app.northstar.module.RemotePress
import app.northstar.module.ModuleHost
import app.northstar.module.ReplayStep
import app.northstar.module.StatusChip
import app.northstar.module.DeviceLink
import app.northstar.autostart.AutostartModule
import app.northstar.module.settingsPrefs
import app.northstar.recording.RecordingModule
import app.northstar.ridelog.RideLogModule
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import app.northstar.core.remote.RemoteAction
import app.northstar.remote.RemoteModule
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import androidx.core.content.edit

/**
 * The feature modules built into Northstar and which of them are switched on (Menu → Modules, all off by
 * default, except the ones that are always on). The core only talks to modules through here: GPS fixes, map overlays, status markers,
 * notification text, background GPS. A failing module is logged – it never stops navigation.
 */
object Modules : ModuleRegistry(listOf(RecordingModule, app.northstar.brouter.BRouterModule, app.northstar.graphhopper.GraphHopperModule, RemoteModule, AutostartModule, app.northstar.group.GroupModule, app.northstar.camera.CameraModule, app.northstar.phone.PhoneModule, app.northstar.publiclands.PublicLandsModule, app.northstar.overlays.OverlaysModule, RideLogModule)) {
    lateinit var host: AppHost
        private set

    /** At app start: switch on what was on. */
    fun init(app: Application) {
        host = AppHost(app)
        start(app.settingsPrefs("modules"), host)
    }
}

/** Which of [all] are switched on (stored in [prefs]) and the calls to them – [Modules] in the app, own instances in tests. */
@OptIn(ExperimentalCoroutinesApi::class)
open class ModuleRegistry(
    /** All modules, in the order of the module list. */
    val all: List<NorthstarModule>,
) {
    private lateinit var prefs: SharedPreferences
    private lateinit var moduleHost: ModuleHost

    private val _enabled = MutableStateFlow<List<NorthstarModule>>(emptyList())
    /** Switched-on modules (in [all] order). */
    val enabled: StateFlow<List<NorthstarModule>> = _enabled.asStateFlow()

    /** The module whose files are loaded together with the maps; null = none is on. */
    val mapCompanion: MapCompanion? get() = _enabled.value.firstNotNullOfOrNull { it.mapCompanion }

    /** Switch on what was on. */
    fun start(prefs: SharedPreferences, host: ModuleHost) {
        this.prefs = prefs
        moduleHost = host
        _enabled.value = all.filter { it.alwaysOn || prefs.getBoolean(it.id, false) }
        for (m in _enabled.value) guarded(m, "enable") { m.onEnable(host) }
    }

    fun setEnabled(module: NorthstarModule, on: Boolean) {
        if (module.alwaysOn || on == (module in _enabled.value)) return
        prefs.edit { putBoolean(module.id, on) }
        if (on) {
            synchronized(this) {
                _enabled.value = all.filter { it === module || it in _enabled.value }
                guarded(module, "enable") { module.onEnable(moduleHost) }
                val (track, reversed) = followed
                guarded(module, "onTrack") { module.onTrack(track, reversed) }
            }
        } else {
            guarded(module, "disable") { module.onDisable() }
            _enabled.value = _enabled.value - module
        }
        moduleHost.redrawMap()
    }

    fun byId(id: String?): NorthstarModule? = all.firstOrNull { it.id == id }

    fun onFix(fix: GpsFix) {
        for (m in _enabled.value) guarded(m, "onFix") { m.onFix(fix) }
    }

    fun onNavigation(state: NavState) {
        for (m in _enabled.value) guarded(m, "onNavigation") { m.onNavigation(state) }
    }

    /** Track the navigation follows – remembered for modules switched on later. */
    private var followed: Pair<Track?, Boolean> = null to false

    /** Called by the navigation inside its lock, so it is in order with the fixes. */
    @Synchronized
    fun onTrack(track: Track?, reversed: Boolean) {
        followed = track to reversed
        for (m in _enabled.value) guarded(m, "onTrack") { m.onTrack(track, reversed) }
    }

    /** What is running in the switched-on modules and would be cut off by a restart of Northstar. */
    fun running(): List<String> = _enabled.value.mapNotNull { m ->
        var what: String? = null
        guarded(m, "running") { what = m.running() }
        what
    }

    /** A hardware key: the first switched-on module that handles it wins. */
    fun onKey(keyCode: Int, down: Boolean): Boolean {
        for (m in _enabled.value) {
            var handled = false
            guarded(m, "onKey") { handled = m.onKey(keyCode, down) }
            if (handled) return true
        }
        return false
    }

    /** Every key/joystick input, described – key monitors (remote module page). */
    fun onInputSeen(description: String) {
        for (m in _enabled.value) guarded(m, "onInputSeen") { m.onInputSeen(description) }
    }

    fun onFrames(stats: FrameStats) {
        for (m in _enabled.value) if (m.wantsFrameStats) guarded(m, "onFrames") { m.onFrames(stats) }
    }

    /** True while a switched-on module wants drawing statistics. */
    val wantFrameStats: Flow<Boolean> = _enabled.map { list -> list.any { it.wantsFrameStats } }

    /** Status line markers of the switched-on modules. */
    val statusChips: Flow<List<StatusChip>> = _enabled.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptyList()) else combine(list.map { it.statusChip }) { it.filterNotNull() }
    }

    /** Bluetooth devices of the switched-on modules, for the right of the status line. */
    val devices: Flow<List<DeviceLink>> = _enabled.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptyList()) else combine(list.map { it.device }) { it.filterNotNull() }
    }

    /** Short messages of the switched-on modules at the top of the map. */
    val mapNotes: Flow<List<MapNote>> = _enabled.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptyList()) else combine(list.map { it.mapNote }) { it.filterNotNull() }
    }

    /** A press of the remote without another meaning right now: the first switched-on module that uses it wins. */
    fun onRemotePress(press: RemotePress): Boolean {
        for (m in _enabled.value) {
            var used = false
            guarded(m, "onRemotePress") { used = m.onRemotePress(press) }
            if (used) return true
        }
        return false
    }

    /** Buttons of the switched-on modules in the button bar on the map. */
    val mapButtons: Flow<List<Pair<NorthstarModule, MapButton>>> = _enabled.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptyList()) else combine(list.map { m -> m.mapButton.map { b -> b?.let { m to it } } }) { it.filterNotNull() }
    }

    fun onMapButton(module: NorthstarModule) {
        if (module in _enabled.value) guarded(module, "onMapButton") { module.onMapButton() }
    }

    /** Notification text: the first module that has one (null = default text). */
    val notificationText: Flow<String?> = _enabled.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(null) else combine(list.map { it.notificationText }) { t -> t.firstOrNull { it != null } }
    }

    /** True while a module needs GPS with Northstar in the background. */
    val keepsGpsRunning: Flow<Boolean> = _enabled.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(false) else combine(list.map { it.keepsGpsRunning }) { b -> b.any { it } }
    }

    private inline fun guarded(m: NorthstarModule, what: String, block: () -> Unit) {
        try { block() } catch (e: Exception) { Log.e(TAG, "module ${m.id}: $what failed", e) }
    }

    private companion object {
        const val TAG = "Modules"
    }
}

/** What Northstar offers the modules. */
class AppHost(private val app: Application) : ModuleHost {
    override val context: Context get() = app
    override val debugBuild = BuildConfig.DEBUG

    /** Set by the screen while the map exists. */
    @Volatile var mapRedraw: (() -> Unit)? = null

    private val _tracksChanged = MutableStateFlow(0)
    /** Counts tracks added by modules – the screen reloads its track list. */
    val tracksChanged: StateFlow<Int> = _tracksChanged.asStateFlow()

    override fun startGps() {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            NavService.start(app)
        }
    }

    override fun lastFix() = LastPosition.last

    override fun redrawMap() { mapRedraw?.invoke() }

    override fun addTrack(file: File): String {
        val entry = GpxRepository(app).importFile(file)
        _tracksChanged.update { it + 1 }
        return entry.title
    }

    /** A replayed ride wants this track followed – the screen does it (it owns the track list). */
    class FollowRequest(val step: ReplayStep.Follow) {
        /** Set by the screen: the track is neither in the list nor in the log – the replay goes on without it. */
        @Volatile var missing = false
    }

    private val _followRequest = MutableStateFlow<FollowRequest?>(null)
    val followRequest: StateFlow<FollowRequest?> = _followRequest.asStateFlow()

    /** Followed track (key, reversed) before the replay changed it – followed again afterwards. */
    var beforeReplay: Pair<String?, Boolean>? = null

    override val replaying: StateFlow<Boolean> get() = LocationHub.replayingRide

    override fun replay(steps: List<ReplayStep>, speed: Double) {
        NavService.replay(app, RideReplay(steps, speed) { step -> follow(step) })
    }

    override fun stopReplay() = NavService.stopSimulation(app)

    /** Asks the screen to follow the track and waits until the navigation follows it (max. 10 s). */
    private suspend fun follow(step: ReplayStep.Follow) {
        fun done(): Boolean {
            val (track, reversed) = Navigation.followed
            return if (step.fingerprint == null) track == null
            else track != null && reversed == step.reversed && RideLogFormat.fingerprint(track) == step.fingerprint
        }
        if (done()) return
        val request = FollowRequest(step)
        _followRequest.value = request
        withTimeoutOrNull(10_000) { while (!done() && !request.missing) delay(100) }
            ?: Log.w("Modules", "replay: track ${step.fingerprint} not followed – is Northstar in the background?")
    }

    /** Called by the screen when a replay has ended. */
    fun replayEnded() { _followRequest.value = null }

    private val _remoteActions = MutableSharedFlow<RemoteAction>(extraBufferCapacity = 32)
    /** What remote controls ask for – carried out by the screen (screen/RemoteSync.kt). */
    val remoteActions: SharedFlow<RemoteAction> = _remoteActions.asSharedFlow()

    /** The remote is in its menu mode. Kept here, because the remote stays in it when the screen is made anew. */
    @Volatile var remoteMenuMode = false
        private set

    override fun remote(action: RemoteAction) {
        if (action is RemoteAction.MenuMode) remoteMenuMode = action.on
        _remoteActions.tryEmit(action)
    }
}
