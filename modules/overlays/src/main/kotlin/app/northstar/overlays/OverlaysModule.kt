package app.northstar.overlays

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import app.northstar.core.overlay.DemoRide
import app.northstar.core.overlay.OverlayPack
import app.northstar.core.remote.RemoteAction
import app.northstar.module.MapOverlay
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.module.ReplayStep
import app.northstar.module.TrackOverlay
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Module "Region overlays": tile overlays for a region in one MBTiles file each, e.g. the byways of a UK county.
 * Everything is drawn from the device. For now the packs come with the test build; downloading them comes later.
 */
@SuppressLint("StaticFieldLeak") // application context only
object OverlaysModule : NorthstarModule() {
    override val id = "overlays"
    override val title = "Region overlays"
    override val description = "UK byways open to all traffic as a map overlay (offline)"
    override val icon = NorthstarIcons.Layers

    private var host: ModuleHost? = null
    private var overlay: RegionOverlay? = null
    private var dots: TrackDots? = null
    private var scope: CoroutineScope? = null

    /** Open tiles of the shown packs – read by the drawing thread. */
    @Volatile private var open: List<PackTiles> = emptyList()

    private val _packs = MutableStateFlow<List<OverlayPack>>(emptyList())
    val packs: StateFlow<List<OverlayPack>> = _packs.asStateFlow()

    private val _shown = MutableStateFlow(emptySet<String>())
    /** Keys of the packs drawn on the map: off until the rider switches them on (prefs "overlays"). */
    val shown: StateFlow<Set<String>> = _shown.asStateFlow()

    private val _opacity = MutableStateFlow(DEFAULT_OPACITY)
    val opacity: StateFlow<Int> = _opacity.asStateFlow()

    private val _trackDots = MutableStateFlow(true)
    /** Green dots on the tracks where they run on a byway. */
    val trackDots: StateFlow<Boolean> = _trackDots.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private fun prefs(c: Context) = c.getSharedPreferences("overlays", Context.MODE_PRIVATE)

    override fun onEnable(host: ModuleHost) {
        this.host = host
        val p = prefs(host.context)
        _opacity.value = p.getInt(KEY_OPACITY, DEFAULT_OPACITY).coerceIn(OPACITIES.first(), OPACITIES.last())
        _trackDots.value = p.getBoolean(KEY_DOTS, true)
        overlay = RegionOverlay({ open }, { _opacity.value / 100f })
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        dots = TrackDots(s) { s.launch { this@OverlaysModule.host?.redrawMap() } }
        s.launch {
            val list = withContext(Dispatchers.IO) { runCatching { PackStore(host.context).packs() } }
                .onFailure { Log.w("Overlays", "no packs", it); _message.value = "No overlay packs in this version." }.getOrDefault(emptyList())
            _packs.value = list
            _shown.value = list.map { it.key }.filter { p.getBoolean(it, false) }.toSet()
            for (pack in list) if (pack.key in _shown.value) load(pack)
        }
    }

    override fun onDisable() {
        scope?.cancel(); scope = null
        val old = open
        open = emptyList()
        dots?.setPacks(emptyList()); dots = null
        old.forEach { it.close() }
        overlay = null; host = null
        _message.value = null
    }

    override val mapOverlay: MapOverlay? get() = overlay
    override val trackOverlay: TrackOverlay? get() = dots

    private fun packsChanged() { dots?.setPacks(if (_trackDots.value) open else emptyList()) }

    fun setTrackDots(on: Boolean) {
        _trackDots.value = on
        packsChanged()
        host?.let { h -> prefs(h.context).edit { putBoolean(KEY_DOTS, on) }; h.redrawMap() }
    }

    fun show(pack: OverlayPack, on: Boolean) {
        val h = host ?: return
        _shown.value = if (on) _shown.value + pack.key else _shown.value - pack.key
        prefs(h.context).edit { putBoolean(pack.key, on) }
        if (on) scope?.launch { load(pack) } else {
            val (gone, stay) = open.partition { it.pack.key == pack.key }
            open = stay
            packsChanged()
            gone.forEach { it.close() }
            h.redrawMap()
        }
    }

    /** Copies the pack to the device if needed and opens it. Main thread; the work itself runs on IO. */
    private suspend fun load(pack: OverlayPack) {
        val h = host ?: return
        _message.value = null
        val tiles = withContext(Dispatchers.IO) { runCatching { PackTiles(pack, PackStore(h.context).install(pack)) } }
            .onFailure { Log.w("Overlays", "pack ${pack.key}", it); _message.value = "The overlay “${pack.region}” could not be opened: ${it.message}" }
            .getOrNull() ?: return
        // Switched off (or opened a second time) in the meantime
        if (host !== h || pack.key !in _shown.value || open.any { it.pack.key == pack.key }) { tiles.close(); return }
        open = open + tiles
        packsChanged()
        h.redrawMap()
    }

    fun setOpacity(percent: Int) {
        _opacity.value = percent
        host?.let { h -> prefs(h.context).edit { putInt(KEY_OPACITY, percent) }; h.redrawMap() }
    }

    /** Test packs: rides along a byway, so the overlay can be looked at from anywhere ("Stop replay" on the map ends it). */
    fun startDemo(pack: OverlayPack) {
        // Without a map for the region Northstar starts zoomed out to the world – there the lines are not drawn
        overlay?.lastZoom?.let { z -> repeat((DEMO_ZOOM - z).coerceIn(0, 20)) { host?.remote(RemoteAction.ZoomIn) } }
        host?.replay(DemoRide.fixes(pack.demo).mapIndexed { i, f -> ReplayStep.Fix(f, if (i == 0) 0 else 1000) }, 1.0)
    }

    @Composable
    override fun Page(host: ModuleHost) = OverlaysPage()

    private const val DEMO_ZOOM = 14
    private const val KEY_OPACITY = "opacity"
    private const val KEY_DOTS = "trackDots"

    /** Lines need to be stronger than the area overlays of "US public lands". */
    const val DEFAULT_OPACITY = 80
    val OPACITIES = listOf(40, 60, 80, 100)
}
