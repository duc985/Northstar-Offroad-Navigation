package app.northstar.overlays

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import app.northstar.core.overlay.OverlayCredits
import app.northstar.core.overlay.OverlayPack
import app.northstar.core.settings.RestartHold
import app.northstar.module.MapOverlay
import app.northstar.module.ModuleCredits
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.module.TrackOverlay
import app.northstar.module.settingsPrefs
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

/** A region in the list: its pack and what is on the device. */
internal data class Region(
    val pack: OverlayPack,
    val downloaded: Boolean,
    /** The file on the device is older than the list. */
    val outdated: Boolean,
    val bytes: Long,
    val shown: Boolean,
    /** Percent while it is downloaded. */
    val progress: Int? = null,
)

/**
 * Module "UK byways": tile overlays for a region in one MBTiles file each, downloaded when the rider switches a region
 * on ([PackSource]) and drawn from the device ([RegionOverlay], dots on tracks: [TrackDots]).
 */
@SuppressLint("StaticFieldLeak") // application context only
object OverlaysModule : NorthstarModule() {
    override val id = "overlays"
    override val title = "UK byways"
    override val description = "Byways open to all traffic (BOATs) as a map overlay (Wales and parts of England, offline)"
    override val icon = NorthstarIcons.Route

    private var host: ModuleHost? = null
    private var overlay: RegionOverlay? = null
    private var dots: TrackDots? = null
    private var scope: CoroutineScope? = null
    private var store: PackStore? = null
    private val jobs = HashMap<String, Job>()

    /** One download at a time, and no list change in between. */
    private val network = Mutex()

    /** Open tiles of the shown packs – read by the drawing thread. */
    @Volatile private var open: List<PackTiles> = emptyList()

    private val _regions = MutableStateFlow<List<Region>>(emptyList())
    internal val regions: StateFlow<List<Region>> = _regions.asStateFlow()

    private val _opacity = MutableStateFlow(DEFAULT_OPACITY)
    val opacity: StateFlow<Int> = _opacity.asStateFlow()

    private val _trackDots = MutableStateFlow(true)
    /** Green dots on the tracks where they run on a byway. */
    val trackDots: StateFlow<Boolean> = _trackDots.asStateFlow()

    private val _checking = MutableStateFlow(false)
    /** The list is being loaded, or the regions updated. */
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private fun prefs(c: Context) = c.settingsPrefs("overlays")

    override fun onEnable(host: ModuleHost) {
        this.host = host
        val p = prefs(host.context)
        _opacity.value = p.getInt(KEY_OPACITY, DEFAULT_OPACITY).coerceIn(OPACITIES.first(), OPACITIES.last())
        _trackDots.value = p.getBoolean(KEY_DOTS, true)
        store = PackSource.store(host.context)
        overlay = RegionOverlay({ open }, { _opacity.value / 100f })
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        dots = TrackDots(s) { s.launch { this@OverlaysModule.host?.redrawMap() } }
        s.launch {
            readList()
            for (r in _regions.value) if (r.shown) openTiles(r.pack)
        }
    }

    override fun onDisable() {
        scope?.cancel(); scope = null
        jobs.clear()
        val old = open
        open = emptyList()
        dots?.setPacks(emptyList()); dots = null
        old.forEach { it.close() }
        overlay = null; host = null; store = null
        _message.value = null; _checking.value = false; _regions.value = emptyList()
    }

    override fun disableWarning(): String? =
        if (jobs.values.any { it.isActive }) "A region is being downloaded. Switching off stops the download." else null

    override fun running(): String? = RestartHold.DOWNLOAD.takeIf { jobs.values.any { it.isActive } }

    override val mapOverlay: MapOverlay? get() = overlay
    override val trackOverlay: TrackOverlay? get() = dots

    /** Sources and licenses, also while switched off. Any thread. */
    override fun credits(context: Context) = ModuleCredits(title, OverlayCredits.paragraphs(PackSource.store(context).catalog().packs))

    private fun packsChanged() {
        dots?.setPacks(if (_trackDots.value) open else emptyList())
        host?.redrawMap()
    }

    fun setTrackDots(on: Boolean) {
        _trackDots.value = on
        packsChanged()
        host?.let { h -> prefs(h.context).edit { putBoolean(KEY_DOTS, on) } }
    }

    fun setOpacity(percent: Int) {
        _opacity.value = percent
        host?.let { h -> prefs(h.context).edit { putInt(KEY_OPACITY, percent) }; h.redrawMap() }
    }

    /** Switches a region on – downloading it first if needed – or off (also stops its download). Main thread. */
    internal fun show(key: String, on: Boolean) {
        val h = host ?: return
        jobs.remove(key)?.cancel()
        _message.value = null
        prefs(h.context).edit { putBoolean(key, on) }
        if (!on) {
            update(key) { it.copy(shown = false, progress = null) }
            closeTiles(key)
            return
        }
        jobs[key] = scope?.launch {
            val region = _regions.value.firstOrNull { it.pack.key == key } ?: return@launch
            if (!region.downloaded && !fetch(key, region.pack.region)) return@launch
            update(key) { it.copy(shown = true) }
            openTiles(_regions.value.first { it.pack.key == key }.pack)
        } ?: return
    }

    /** Loads the current list and the regions on the device that have changed. Main thread. */
    fun checkForUpdates() {
        if (_checking.value) return
        _checking.value = true; _message.value = null
        jobs[UPDATE] = scope?.launch {
            try {
                val s = store ?: return@launch
                network.withLock { withContext(Dispatchers.IO) { s.refresh() } }
                readList()
                val old = _regions.value.filter { it.outdated }
                val done = old.count { r ->
                    fetch(r.pack.key, r.pack.region, refresh = false).also { ok ->
                        if (ok && r.shown) { closeTiles(r.pack.key); openTiles(r.pack) }
                    }
                }
                if (done == old.size) _message.value = if (done == 0) "Everything is up to date." else "Updated: ${old.joinToString { it.pack.region }}."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Overlays", "update", e)
                _message.value = "The list of regions could not be loaded. Is the device online?"
            } finally {
                _checking.value = false
            }
        } ?: return
    }

    /** Deletes the files of the regions that are switched off. */
    fun deleteUnused() {
        val keys = _regions.value.filter { !it.shown && it.progress == null }.map { it.pack.key }
        val s = store ?: return
        scope?.launch { withContext(Dispatchers.IO) { keys.forEach(s::delete) }; readList() }
    }

    /** Downloads a region with the newest list, so that a closure added meanwhile counts. False = failed (message set). */
    private suspend fun fetch(key: String, name: String, refresh: Boolean = true): Boolean {
        val s = store ?: return false
        update(key) { it.copy(progress = 0) }
        try {
            network.withLock {
                withContext(Dispatchers.IO) {
                    val list = if (refresh) s.refresh() else s.catalog()
                    val pack = list.packs.firstOrNull { it.key == key } ?: throw java.io.IOException("no longer in the list")
                    s.download(pack) { percent -> ensureActive(); update(key) { it.copy(progress = percent) } }
                }
            }
            readList()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Overlays", "download $key", e)
            val offline = e is UnknownHostException || e is SocketException || e is SocketTimeoutException
            val reason = if (offline) "Is the device online?" else "Reason: ${e.message ?: "unknown"}."
            _message.value = "“$name” could not be downloaded. $reason"
            return false
        } finally {
            update(key) { it.copy(progress = null) }
        }
    }

    private fun update(key: String, change: (Region) -> Region) {
        while (true) {
            val old = _regions.value
            if (_regions.compareAndSet(old, old.map { if (it.pack.key == key) change(it) else it })) return
        }
    }

    /** Reads the list and what is on the device. */
    private suspend fun readList() {
        val h = host ?: return; val s = store ?: return
        val p = prefs(h.context)
        val list = withContext(Dispatchers.IO) {
            runCatching {
                s.catalog().packs.map { pack ->
                    val there = s.file(pack) != null
                    Region(pack, there, there && !s.isCurrent(pack), s.bytes(pack.key), there && p.getBoolean(pack.key, false))
                }
            }
        }.onFailure { Log.w("Overlays", "no list", it); _message.value = "The list of regions could not be read." }.getOrNull() ?: return
        if (host !== h) return
        while (true) {
            val old = _regions.value
            val running = old.associate { it.pack.key to it.progress }
            if (_regions.compareAndSet(old, list.map { it.copy(progress = running[it.pack.key]) })) return
        }
    }

    private suspend fun openTiles(pack: OverlayPack) {
        val h = host ?: return; val s = store ?: return
        val tiles = withContext(Dispatchers.IO) { runCatching { PackTiles(pack, s.file(pack) ?: throw java.io.IOException("no file")) } }
            .onFailure { Log.w("Overlays", "pack ${pack.key}", it); _message.value = "The overlay “${pack.region}” could not be opened." }
            .getOrNull() ?: return
        // Switched off (or opened a second time) in the meantime
        if (host !== h || _regions.value.none { it.pack.key == pack.key && it.shown } || open.any { it.pack.key == pack.key }) { tiles.close(); return }
        open = open + tiles
        packsChanged()
    }

    private fun closeTiles(key: String) {
        val (gone, stay) = open.partition { it.pack.key == key }
        open = stay
        packsChanged()
        gone.forEach { it.close() }
    }

    @Composable
    override fun Page(host: ModuleHost) = OverlaysPage()

    private const val KEY_OPACITY = "opacity"
    private const val KEY_DOTS = "trackDots"
    private const val UPDATE = "" // job of [checkForUpdates], no pack has this key

    /** Lines need to be stronger than the area overlays of "US public lands". */
    const val DEFAULT_OPACITY = 80
    val OPACITIES = listOf(40, 60, 80, 100)
}
