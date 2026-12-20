package app.northstar.publiclands

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.northstar.core.publiclands.LatLonBox
import app.northstar.core.publiclands.PublicLandLayer
import app.northstar.core.publiclands.PublicLandTiles
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.module.MapOverlay
import app.northstar.ui.NorthstarIcons
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Module "US public lands": the USFS Motor Vehicle Use Map (which forest roads and trails are open to motor vehicles)
 * and the BLM Surface Management map (who manages the land) as semi-transparent overlays on the map.
 *
 * Offline first: the tiles are downloaded for the visible map area when the rider taps "Download visible area" and
 * drawn from the device afterwards – riding, Northstar never asks the services.
 */
@SuppressLint("StaticFieldLeak") // application context only
object PublicLandsModule : NorthstarModule() {
    override val id = "publiclands"
    override val title = "US public lands"
    override val description = "Forest Service MVUM roads and BLM land ownership as map overlays (USA, offline)"
    override val icon = NorthstarIcons.Layers

    private var host: ModuleHost? = null
    private var store: TileStore? = null
    private var download: TileDownload? = null
    private var overlay: PublicLandOverlay? = null
    private var scope: CoroutineScope? = null
    private var job: Job? = null

    private val _shown = MutableStateFlow(emptySet<PublicLandLayer>())
    /** Layers drawn on the map: both off until the rider switches them on (stored in prefs "publiclands", in the backup). */
    val shown: StateFlow<Set<PublicLandLayer>> = _shown.asStateFlow()

    private val _opacity = MutableStateFlow(DEFAULT_OPACITY)
    /** Opacity of the overlays in percent. */
    val opacity: StateFlow<Int> = _opacity.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    /** Result of the last download (or why it did not start). */
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _changes = MutableStateFlow(0)
    /** Counts additions and deletions of tiles (the page re-reads the disk usage). */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("publiclands", Context.MODE_PRIVATE)

    override fun onEnable(host: ModuleHost) {
        this.host = host
        val p = prefs(host.context)
        _shown.value = PublicLandLayer.entries.filter { p.getBoolean(it.key, false) }.toSet()
        _opacity.value = p.getInt(KEY_OPACITY, DEFAULT_OPACITY).coerceIn(OPACITIES.first(), OPACITIES.last())
        val s = TileStore(host.context)
        store = s
        val ov = PublicLandOverlay(
            s, layers = { PublicLandLayer.entries.filter { it in _shown.value } }, alpha = { _opacity.value / 100f },
            screenPx = { host.context.resources.displayMetrics.let { it.widthPixels to it.heightPixels } },
        )
        overlay = ov
        download = TileDownload(s) { ov.tilesChanged(); _changes.value++; host.redrawMap() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    override fun onDisable() {
        job?.cancel(); job = null
        scope = null
        overlay = null; download = null; store = null; host = null
        _message.value = null
    }

    override fun disableWarning(): String? =
        if (job?.isActive == true) "The download of US public land tiles stops. Switch off anyway?" else null

    override val mapOverlay: MapOverlay? get() = overlay

    /** Download progress; null = none running. */
    val progress: StateFlow<DownloadProgress?>? get() = download?.progress

    fun show(layer: PublicLandLayer, on: Boolean) {
        _shown.value = if (on) _shown.value + layer else _shown.value - layer
        host?.let { h -> prefs(h.context).edit { putBoolean(layer.key, on) }; h.redrawMap() }
    }

    fun setOpacity(percent: Int) {
        _opacity.value = percent
        host?.let { h -> prefs(h.context).edit { putInt(KEY_OPACITY, percent) }; h.redrawMap() }
    }

    /** The visible map area, from the last drawn map frame; null before the map was drawn with the module on. */
    fun visibleArea(): LatLonBox? = overlay?.visible?.let { v -> PublicLandTiles.box(v[0], v[1], v[2], v[3]) }

    /** Tiles that "Download visible area" would fetch for the layers shown. */
    fun tilesFor(box: LatLonBox): Long = PublicLandLayer.entries.filter { it in _shown.value }.sumOf { PublicLandTiles.count(it, box) }

    /** Starts the download of the shown layers for [box] (the page checked the size). */
    fun startDownload(box: LatLonBox) {
        val d = download ?: return; val sc = scope ?: return
        if (job?.isActive == true) return
        val layers = PublicLandLayer.entries.filter { it in _shown.value }
        if (layers.isEmpty()) { _message.value = "Switch on at least one overlay first."; return }
        _message.value = null
        job = sc.launch {
            val failed = runCatching { d.run(layers, box) }.getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) { _message.value = "Download stopped – tap again to continue."; throw e }
                -1
            }
            _message.value = when {
                failed < 0 -> "Download failed – check the internet connection and try again."
                failed > 0 -> "Done, $failed tiles could not be loaded – tap again to retry them."
                else -> "Done – the overlays now work offline in this area."
            }
        }
    }

    fun stopDownload() { job?.cancel() }

    /** Tiles and bytes of [layer] on the device. */
    suspend fun usage(layer: PublicLandLayer): Pair<Int, Long> =
        store?.let { s -> withContext(Dispatchers.IO) { s.usage(layer) } } ?: (0 to 0L)

    suspend fun delete(layer: PublicLandLayer) {
        val s = store ?: return
        if (job?.isActive == true) return
        withContext(Dispatchers.IO) { s.delete(layer) }
        overlay?.tilesChanged(); _changes.value++
        host?.redrawMap()
    }

    @Composable
    override fun Page(host: ModuleHost) = PublicLandsPage()

    /** Opacity choices in percent. */
    val OPACITIES = listOf(30, 40, 50, 60)
    private const val DEFAULT_OPACITY = 40
    private const val KEY_OPACITY = "opacity"
}
