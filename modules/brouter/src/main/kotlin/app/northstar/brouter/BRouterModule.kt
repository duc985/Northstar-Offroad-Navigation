package app.northstar.brouter

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import app.northstar.core.GeoPoint
import app.northstar.core.download.DownloadEnded
import app.northstar.core.route.BRouterFormat
import app.northstar.core.route.BRouterProfiles
import app.northstar.core.route.Route
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.core.route.RoutingRegions
import app.northstar.core.route.RoutingTiles
import app.northstar.module.MapOverlay
import app.northstar.module.ModuleHost
import app.northstar.module.NorthstarModule
import app.northstar.module.RouteProvider
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Module "Offline routing": routes to the destination computed on the device by the built-in BRouter engine
 * ([BRouterEngine], in a process of its own) with Northstar's motorcycle profiles (assets/brouter). The rider
 * downloads the routing files on the module's page ([SegmentStore]).
 */
@SuppressLint("StaticFieldLeak") // application context only
object BRouterModule : NorthstarModule() {
    override val id = "brouter"
    override val title = "Offline routing"
    override val description = "Navigate to the destination without internet"
    override val icon = NorthstarIcons.Route

    private var context: Context? = null
    private var scope: CoroutineScope? = null
    private var store: SegmentStore? = null
    private var worker: Job? = null

    /** Which files exist and what a country needs; null until read. */
    private val _regions = MutableStateFlow<RoutingRegions?>(null)
    internal val regions: StateFlow<RoutingRegions?> = _regions.asStateFlow()

    private val _files = MutableStateFlow<List<Segment>>(emptyList())
    internal val files: StateFlow<List<Segment>> = _files.asStateFlow()

    /** Files still to load with their percentage; the first one is being loaded. */
    private val _queue = MutableStateFlow<List<Pair<String, Int>>>(emptyList())
    internal val queue: StateFlow<List<Pair<String, Int>>> = _queue.asStateFlow()

    /** Files the last route asked for in vain. */
    private val _missing = MutableStateFlow<Set<String>>(emptySet())
    internal val missing: StateFlow<Set<String>> = _missing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    internal val message: StateFlow<String?> = _message.asStateFlow()

    /** Area of the last drawn map frame (normalized Mercator: minX, minY, maxX, maxY). */
    @Volatile private var visible: DoubleArray? = null

    override fun onEnable(host: ModuleHost) {
        val c = host.context
        context = c
        store = SegmentStore(SegmentStore.dir(c), verify = { RoutingClient.check(c, it) })
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s ->
            s.launch {
                _regions.value = withContext(Dispatchers.IO) {
                    RoutingRegions.parse(c.assets.open("brouter/regions.txt").bufferedReader().use { it.readText() })
                }
                readFiles()
            }
        }
    }

    override fun onDisable() {
        scope?.cancel(); scope = null; worker = null
        context = null; store = null; visible = null
        _queue.value = emptyList(); _missing.value = emptySet(); _message.value = null; _files.value = emptyList()
    }

    override fun disableWarning(): String? =
        if (_queue.value.isNotEmpty()) "Routing files are being downloaded. Switching off stops the download." else null

    override val routeProvider: RouteProvider = object : RouteProvider {
        override val label = "Offline"
        override val online = false
        override fun route(from: GeoPoint, to: GeoPoint, profile: RouteProfile, headingDeg: Double?, avoid: RouteAvoid): Route {
            val c = context ?: throw RoutingException("Offline routing is switched off")
            _missing.value = emptySet()
            val text = RoutingClient.route(c, from, to, BRouterProfiles.apply(profileText(c, profile), avoid), headingDeg) { tile ->
                // BRouter names only the first one it misses: start and destination are needed in any case
                val there = _files.value.map { it.name }
                _missing.value = (setOf(tile, RoutingTiles.of(from), RoutingTiles.of(to)) - there.toSet()).filter { exists(it) }.toSet()
            }
            return BRouterFormat.parse(text)
        }
    }

    private fun exists(tile: String) = _regions.value?.exists(tile) ?: true

    private fun profileText(c: Context, p: RouteProfile): String {
        val file = when (p) { RouteProfile.ROAD -> "northstar-road.brf"; RouteProfile.OFFROAD -> "northstar-offroad.brf" }
        return c.assets.open("brouter/$file").bufferedReader().use { it.readText() }
    }

    /** Draws nothing, only remembers the area for "Files for the map area". */
    override val mapOverlay = MapOverlay { _, frame ->
        visible = doubleArrayOf(frame.minX(0f), frame.minY(0f), frame.maxX(0f), frame.maxY(0f))
    }

    /** Files for the area the map shows; empty = zoomed out too far, or open sea. */
    internal fun filesForMap(): List<String> {
        val v = visible ?: return emptyList()
        return RoutingTiles.inMercator(v[0], v[1], v[2], v[3]).filter(::exists)
    }

    /** Loads [names] one after the other. Main thread. */
    internal fun download(names: Collection<String>) {
        val waiting = _queue.value.map { it.first }
        _queue.update { q -> q + names.filter { it !in waiting }.map { it to 0 } }
        _message.value = null
        if (worker?.isActive != true) worker = scope?.launch { while (_queue.value.isNotEmpty()) load(_queue.value.first().first) }
    }

    /** Stops the running download and forgets the waiting ones. Main thread. */
    internal fun stop() {
        val running = _queue.value.firstOrNull()?.first
        val old = worker; val s = store
        old?.cancel(); worker = null
        _queue.value = emptyList()
        if (running != null) scope?.launch { old?.join(); withContext(Dispatchers.IO) { if (_queue.value.none { it.first == running }) s?.discardPartial(running) } }
    }

    internal fun delete(name: String) {
        val s = store ?: return
        scope?.launch { withContext(Dispatchers.IO) { s.delete(name) }; readFiles() }
    }

    private suspend fun load(name: String) {
        val s = store ?: return
        try {
            withContext(Dispatchers.IO) {
                s.download(name, check = { if (!isActive) throw DownloadEnded("stopped") }) { percent ->
                    _queue.update { q -> q.map { if (it.first == name) name to percent else it } }
                }
            }
            _missing.update { it - name }
            readFiles()
            _queue.update { q -> q.filter { it.first != name } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (scope?.isActive != true || worker?.isCancelled == true) return
            Log.w("Routing", "download $name", e)
            // Without a connection the next file fails too: the rider starts again, a partial file is continued
            _queue.value = emptyList()
            val offline = e is UnknownHostException || e is SocketException || e is SocketTimeoutException
            _message.value = "The routing files could not be downloaded. " +
                if (offline) "Is the device online? The next try continues where this one stopped." else "Reason: ${e.message ?: "unknown"}."
        }
    }

    private suspend fun readFiles() {
        val s = store ?: return
        _files.value = withContext(Dispatchers.IO) { s.list() }
    }

    @Composable
    override fun Page(host: ModuleHost) = BRouterPage()
}
