package app.northstar.module

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.northstar.core.gpx.Track
import app.northstar.core.nav.GpsFix
import app.northstar.core.nav.LastFix
import app.northstar.core.nav.NavState
import app.northstar.core.remote.RemoteAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.GraphicFactory
import java.io.File

/**
 * A feature beyond navigation, switched on and off in Menu → Modules (all off by default).
 * Switched off, none of its code runs: no GPS fixes, nothing on the map, nothing in the menu.
 *
 * A module can only appear in fixed places – a card on the menu start page, a marker in the status
 * line, a layer on the map, the text of the GPS notification – and its own page in Menu → Modules.
 * It never changes the core's pages. Everything it may use from Northstar is in this package and [ModuleHost].
 */
abstract class NorthstarModule {
    /** Stable key (stored setting) – never change it. */
    abstract val id: String
    abstract val title: String
    /** One line in the module list: what it does. */
    abstract val description: String
    abstract val icon: ImageVector
    /** Debug module (testing, field tests): listed in its own section, not needed for riding. */
    open val debug: Boolean get() = false

    /**
     * True: part of every installation – always on, no switch, no page, not in the list of functions. Only for a module
     * that does nothing until the rider uses it and needs no setup.
     */
    open val alwaysOn: Boolean get() = false

    /** Switched on – also at every app start while it is on. Main thread. */
    open fun onEnable(host: ModuleHost) {}

    /** Switched off: finish whatever is running (keep the user's data). Main thread. */
    open fun onDisable() {}

    /**
     * Sources and licenses of data the module shows, for the "About" page – the one thing asked of a module that is
     * switched off. Any thread, may read files, never the network; null = nothing to say (or "About" says it).
     */
    open fun credits(context: Context): ModuleCredits? = null

    /** Asked before switching off if that ends something (e.g. a running recording); null = no question. */
    open fun disableWarning(): String? = null

    /**
     * Something running that a restart of Northstar would cut off, e.g. [app.northstar.core.settings.RestartHold.DOWNLOAD];
     * null = nothing. Loaded settings then wait for the next start. Main thread – keep it short.
     */
    open fun running(): String? = null

    /**
     * Something the rider still has to do before the module works (e.g. an Android permission); null = all fine.
     * Shown in red at the module's switch while it is on, offered right after switching on, asked again every second
     * while the Functions page is open. Main thread – keep it short.
     */
    open fun attention(): ModuleAttention? = null

    /** Every GPS fix while it is on, also with the screen off. Main thread – keep it short. */
    open fun onFix(fix: GpsFix) {}

    /** Result of the navigation engine for every fix (after [onFix]). Main thread – keep it short. */
    open fun onNavigation(state: NavState) {}

    /**
     * The track the navigation follows (null = none) – on every change and once when the module is
     * switched on. Comes in order with the fixes; any thread – keep it short.
     */
    open fun onTrack(track: Track?, reversed: Boolean) {}

    /** True: Northstar measures how smoothly the screen is drawn while it is visible and calls [onFrames]. */
    open val wantsFrameStats: Boolean get() = false

    /** Drawing statistics, about once a minute while Northstar is visible. Main thread. */
    open fun onFrames(stats: FrameStats) {}

    /** Drawn on the map above the tracks and below the followed track, or below all ([MapOverlay.belowTracks]); null = nothing. */
    open val mapOverlay: MapOverlay? get() = null

    /** Marks on the shown tracks themselves, drawn above all of them (e.g. dots on byways); null = nothing. */
    open val trackOverlay: TrackOverlay? get() = null

    /** Short marker in the status line at the top (e.g. "● REC"); null = none. */
    open val statusChip: StateFlow<StatusChip?> get() = ModuleDefaults.noChip

    /** Bluetooth device of the module, shown at the right of the status line (gray / blue = connected); null = none. */
    open val device: StateFlow<DeviceLink?> get() = ModuleDefaults.noDevice

    /** Text of the GPS notification while it matters (e.g. "Recording ride · 42.3 km"); null = default. */
    open val notificationText: StateFlow<String?> get() = ModuleDefaults.noText

    /** True while GPS must keep running with Northstar in the background (otherwise it pauses without a track). */
    open val keepsGpsRunning: StateFlow<Boolean> get() = ModuleDefaults.off

    /**
     * A hardware key while Northstar is in front (e.g. a Bluetooth handlebar remote). True = handled, Northstar and
     * the other modules don't see it. Main thread – keep it short.
     */
    open fun onKey(keyCode: Int, down: Boolean): Boolean = false

    /**
     * Every hardware key or joystick move that reaches Northstar, described in one line (key name, device, source) –
     * for a key monitor. Called before [onKey]. Main thread.
     */
    open fun onInputSeen(description: String) {}

    /** Offers routing to the destination ("Navigate" on the destination card); null = none. */
    open val routeProvider: RouteProvider? get() = null

    /** Files the module needs for the area of every map, loaded together with it; null = none. */
    open val mapCompanion: MapCompanion? get() = null

    /** Offers address/place search in the search dialog (besides the offline map search); null = none. */
    open val placeSearch: PlaceSearchProvider? get() = null

    /** A button in the button bar on the map (e.g. record the ride); null = none. Few: the bar is narrow. */
    open val mapButton: StateFlow<MapButton?> get() = ModuleDefaults.noButton

    /** The [mapButton] was tapped (and confirmed, if it asks). Main thread. */
    open fun onMapButton() {}

    /**
     * Shown on the map above the button bar, below the core's banners (wrong direction, fuel …): short alerts or a
     * row of large buttons while riding (group ride). Empty most of the time;
     * one that stays open needs a ✕ (recording). The followed position moves up above it.
     */
    @Composable
    open fun MapPanel(host: ModuleHost) {}

    /**
     * Small tiles in the lower left of the map, there all the time (e.g. a camera's record button): [sideBySide] on the
     * dashboards and in portrait, else one above the other. Without any: draw nothing at all, not even an empty box.
     */
    @Composable
    open fun MapTiles(host: ModuleHost, sideBySide: Boolean, modifier: Modifier) {}

    /** A short message at the top of the map; the module takes it back itself after a few seconds. Null = none. */
    open val mapNote: StateFlow<MapNote?> get() = ModuleDefaults.noNote

    /**
     * A press of the handlebar remote that has no other meaning at that moment. True = used: the map doesn't react and the
     * other modules don't get it. Main thread.
     */
    open fun onRemotePress(press: RemotePress): Boolean = false

    /** Optional card on the menu start page – for actions needed while riding (large, few). */
    @Composable
    open fun MenuCard(host: ModuleHost) {}

    /** The module's page in Menu → Modules (below the page header with its title). */
    @Composable
    abstract fun Page(host: ModuleHost)
}

/** A card on the "About" page. */
data class ModuleCredits(val title: String, val paragraphs: List<String>)

/** What Northstar offers a module. */
interface ModuleHost {
    /** Application context. */
    val context: Context

    /** Debug build (e.g. simulated rides may be used for testing). */
    val debugBuild: Boolean

    /** Make sure GPS reception is running (e.g. a module just started something that needs positions). */
    fun startGps()

    /**
     * The last position the GPS really measured, also from before a restart; never a simulated one. Null = none known.
     * May be old: see [LastFix.current] and [LastFix.ageMs].
     */
    fun lastFix(): LastFix?

    /** Redraw the map, e.g. after a [MapOverlay] changed without a new GPS fix. */
    fun redrawMap()

    /** Takes a GPX file into Northstar's track list; returns its title. Blocking – call it off the main thread. */
    fun addTrack(file: File): String

    /**
     * Plays a recorded ride instead of GPS (testing): fixes with their original time gaps divided by
     * [speed], track changes as they happened. Ends at the end of the steps, with [stopReplay] or with
     * "Stop simulation" on the map; then the track followed before is followed again and GPS returns.
     */
    fun replay(steps: List<ReplayStep>, speed: Double)

    fun stopReplay()

    /** True while a [replay] runs. */
    val replaying: StateFlow<Boolean>

    /** A remote control asks for something: zoom, pan, recenter, menu navigation. Main thread. */
    fun remote(action: RemoteAction)
}

/** One step of a replayed ride. */
sealed interface ReplayStep {
    /** A GPS fix, [waitMs] of ride time after the previous one. */
    class Fix(val fix: GpsFix, val waitMs: Long) : ReplayStep

    /**
     * Follow the track with this [fingerprint] (`RideLogFormat.fingerprint`, null = stop following). Northstar
     * looks for it in its track list; if it isn't there, [gpx] is added to the list first.
     */
    class Follow(val fingerprint: String?, val gpx: File?, val reversed: Boolean) : ReplayStep
}

/** How smoothly the screen was drawn in a period: frame counts and durations (ms). */
data class FrameStats(
    val periodMs: Long,
    val frames: Int,
    /** Longer than 33 ms (below 30 fps). */
    val slow: Int,
    /** Longer than 700 ms (visible freeze). */
    val frozen: Int,
    val p50Ms: Int,
    val p90Ms: Int,
    val maxMs: Int,
)

/** Marker in the status line. [shortText] is shown on a phone held upright, where room is scarce. */
data class StatusChip(val text: String, val color: Color, val shortText: String = text)

/** A device in the status line: its short name (e.g. "LoRa") with the Bluetooth symbol, blue while [connected]. */
data class DeviceLink(val name: String, val connected: Boolean)

/** Button in the bar on the map. [color]: filled with it (something is running); [confirm]: question asked before the tap counts. */
data class MapButton(val icon: ImageVector, val description: String, val color: Color? = null, val confirm: String? = null)

/** Message at the top of the map ([NorthstarModule.mapNote]); [color]: the dot in front of it. */
data class MapNote(val text: String, val color: Color)

/** Presses of the handlebar remote a module can use ([NorthstarModule.onRemotePress]). */
enum class RemotePress {
    /** A twice in a row while the map follows the position and no button is framed. The first A keeps its function. */
    A_TWICE,
    /** B held; not used by a module = waypoint. */
    B_HELD,
}

/** Draws on the map; runs on the map's render thread. */
fun interface MapOverlay {
    fun draw(canvas: Canvas, frame: MapFrame)

    /** True: part of the map, drawn below all tracks. False: above the tracks, below the followed one. */
    val belowTracks: Boolean get() = false
}

/** Like [MapOverlay], but above the tracks and with the tracks on the map, the followed one included. */
fun interface TrackOverlay {
    fun draw(canvas: Canvas, frame: MapFrame, tracks: List<Track>)
}

/**
 * Where the map is drawn: positions are normalized Web-Mercator coordinates (0..1, see [mercatorX]);
 * screen pixel = coordinate × [worldSize] − origin. Reused between frames – don't keep it.
 */
class MapFrame(
    /** Creates paints and paths. */
    val graphics: GraphicFactory,
    /** Screen density (dp → px). */
    val density: Float,
) {
    var zoom = 0; private set
    var worldSize = 0.0; private set
    var originX = 0.0; private set
    var originY = 0.0; private set
    var width = 0f; private set
    var height = 0f; private set
    /** Map rotation in degrees (track-up); 0 = north up. */
    var rotationDegrees = 0f
        set(value) { field = if (value.isFinite()) value else 0f }
    /** The finished map gets the night filter (brightness inverted); see core `overlay/NightLook.kt` for matching colors. */
    var night = false

    fun x(mercX: Double) = (mercX * worldSize - originX).toFloat()
    fun y(mercY: Double) = (mercY * worldSize - originY).toFloat()

    /** Visible area in Mercator coordinates, widened by [marginPx]. */
    fun minX(marginPx: Float) = (originX - marginPx) / worldSize
    fun minY(marginPx: Float) = (originY - marginPx) / worldSize
    fun maxX(marginPx: Float) = (originX + width + marginPx) / worldSize
    fun maxY(marginPx: Float) = (originY + height + marginPx) / worldSize

    /** Draws [block] (symbols, labels) upright at screen point [x], [y] on a rotated map. */
    inline fun upright(canvas: Canvas, x: Float, y: Float, block: () -> Unit) {
        val r = rotationDegrees
        if (r == 0f) { block(); return }
        canvas.rotate(org.mapsforge.core.model.Rotation(-r, x, y))
        block()
        canvas.rotate(org.mapsforge.core.model.Rotation(r, x, y))
    }

    /** Called by the map before each frame. */
    fun set(zoom: Int, worldSize: Double, originX: Double, originY: Double, width: Float, height: Float) {
        this.zoom = zoom; this.worldSize = worldSize; this.originX = originX; this.originY = originY
        this.width = width; this.height = height
    }

    companion object {
        fun mercatorX(lon: Double) = (lon + 180.0) / 360.0
        fun mercatorY(lat: Double): Double {
            val r = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
            return 0.5 - kotlin.math.ln(kotlin.math.tan(Math.PI / 4 + r / 2)) / (2 * Math.PI)
        }
    }
}

object ModuleDefaults {
    val noChip: StateFlow<StatusChip?> = MutableStateFlow(null)
    val noDevice: StateFlow<DeviceLink?> = MutableStateFlow(null)
    val noButton: StateFlow<MapButton?> = MutableStateFlow(null)
    val noNote: StateFlow<MapNote?> = MutableStateFlow(null)
    val noText: StateFlow<String?> = MutableStateFlow(null)
    val off: StateFlow<Boolean> = MutableStateFlow(false)
}
