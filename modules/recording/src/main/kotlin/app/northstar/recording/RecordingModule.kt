package app.northstar.recording

import app.northstar.core.settings.RestartHold
import app.northstar.core.units
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.northstar.core.nav.GpsFix
import app.northstar.module.NorthstarModule
import app.northstar.module.MapFrame
import app.northstar.module.MapButton
import app.northstar.module.MapOverlay
import app.northstar.module.ModuleHost
import app.northstar.module.StatusChip
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.Cap
import org.mapsforge.core.graphics.Join
import org.mapsforge.core.graphics.Paint
import org.mapsforge.core.graphics.Style

val RecordRed = Color(0xFFFF6B5E)

/**
 * Module "Ride recording": records the ridden track as GPX (also with the screen off), shows it as a
 * red line on the map with its waypoints, pauses and marks waypoints from a panel on the map, lists
 * finished recordings for sharing, saving or adding as a track.
 */
object RecordingModule : NorthstarModule() {
    override val id = "recording"
    override val title = "Ride recording"
    override val description = "Records the ridden track as GPX – share, save or follow it later"
    override val icon = NorthstarIcons.Record

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var host: ModuleHost? = null

    /** FAILED: wanted, but the storage is full. */
    private enum class State { OFF, RUNNING, PAUSED, FAILED }

    private val state = combine(
        TrackRecorder.recording, TrackRecorder.paused, TrackRecorder.stats.map { it?.failed == true }.distinctUntilChanged(),
    ) { on, paused, failed ->
        if (!on) State.OFF else if (paused) State.PAUSED else if (failed) State.FAILED else State.RUNNING
    }

    override fun onEnable(host: ModuleHost) {
        this.host = host
        TrackRecorder.recordSimulated = host.debugBuild
        TrackRecorder.init(host.context)
        host.redrawMap()
    }

    override fun onDisable() {
        panelOpen.value = false
        TrackRecorder.stop()
    }

    override fun disableWarning(): String? =
        if (TrackRecorder.recording.value) "A recording is running. Switching it off stops it and saves what was recorded." else null

    // Also while the cleaned copy of the last recording is being written
    override fun running(): String? = RestartHold.RECORDING.takeIf { TrackRecorder.recording.value || TrackRecorder.cleaning?.isAlive == true }

    // A replayed ride (ride log) is not ridden now – not even in debug builds, which record simulated rides
    override fun onFix(fix: GpsFix) { if (host?.replaying?.value != true) TrackRecorder.onFix(fix) }

    override val statusChip: StateFlow<StatusChip?> = state
        .map {
            when (it) {
                State.OFF -> null
                State.RUNNING -> StatusChip("● REC", RecordRed)
                State.PAUSED -> StatusChip("REC PAUSED", NorthstarColors.Warn, shortText = "PAUSED")
                State.FAILED -> StatusChip("NOT RECORDING", NorthstarColors.Warn, shortText = "NO REC")
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    // Updated every 100 m
    override val notificationText: StateFlow<String?> = combine(TrackRecorder.stats, TrackRecorder.paused) { s, paused ->
        val title = if (paused) "Recording paused" else "Recording ride"
        s?.let { if (it.failed && !paused) STORAGE_FULL else if (it.resuming) title else title + " · " + units.distance(it.distanceM, 1) }
    }
        .stateIn(scope, SharingStarted.Eagerly, null)

    // Paused in the background nothing needs positions (battery)
    override val keepsGpsRunning: StateFlow<Boolean> = state.map { it == State.RUNNING || it == State.FAILED }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** Starts a recording; while one runs it opens the panel with pause, finish and waypoint ([RecordingMapPanel]). */
    override val mapButton: StateFlow<MapButton?> = state
        .map {
            when (it) {
                State.OFF -> MapButton(NorthstarIcons.Record, "Record ride")
                State.RUNNING -> MapButton(NorthstarIcons.Record, "Recording", RecordRed)
                State.PAUSED -> MapButton(NorthstarIcons.Pause, "Recording paused", NorthstarColors.Warn)
                State.FAILED -> MapButton(NorthstarIcons.Record, STORAGE_FULL, NorthstarColors.Warn)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override fun onMapButton() {
        val host = host ?: return
        if (TrackRecorder.recording.value) { panelOpen.value = !panelOpen.value; return }
        if (startRecording(host)) android.widget.Toast.makeText(host.context, "Recording started", android.widget.Toast.LENGTH_SHORT).show()
    }

    override val mapOverlay: MapOverlay = BreadcrumbOverlay()

    @Composable
    override fun MapPanel(host: ModuleHost) = RecordingMapPanel(host)

    @Composable
    override fun MenuCard(host: ModuleHost) = RecordingCard(host)

    @Composable
    override fun Page(host: ModuleHost) = RecordingPage(host)
}

/** The recorded ride as a thin red line with a white edge, its waypoints as blue dots. */
private class BreadcrumbOverlay : MapOverlay {
    private var casing: Paint? = null
    private var line: Paint? = null
    private var dot: Paint? = null
    private var path: org.mapsforge.core.graphics.Path? = null

    override fun draw(canvas: Canvas, frame: MapFrame) {
        if (!TrackRecorder.recording.value) return
        val g = frame.graphics
        val casing = casing ?: stroke(g.createPaint(), 0xFFFFFFFF.toInt(), 6f * frame.density).also { casing = it }
        val line = line ?: stroke(g.createPaint(), RED, 3.5f * frame.density).also { line = it }
        val p = path ?: g.createPath().also { path = it }
        p.clear()
        var any = false
        TrackRecorder.path.visit(
            frame.zoom, frame.minX(MARGIN), frame.minY(MARGIN), frame.maxX(MARGIN), frame.maxY(MARGIN),
            moveTo = { x, y -> p.moveTo(frame.x(x), frame.y(y)) },
            lineTo = { x, y -> p.lineTo(frame.x(x), frame.y(y)); any = true },
        )
        if (any) { canvas.drawPath(p, casing); canvas.drawPath(p, line) }
        val dot = dot ?: g.createPaint().apply { setStyle(Style.FILL) }.also { dot = it }
        for (w in TrackRecorder.waypoints) {
            val x = frame.x(MapFrame.mercatorX(w.lon)); val y = frame.y(MapFrame.mercatorY(w.lat))
            if (x < -MARGIN || y < -MARGIN || x > frame.width + MARGIN || y > frame.height + MARGIN) continue
            dot.setColor(0xFFFFFFFF.toInt()); canvas.drawCircle(x.toInt(), y.toInt(), (9f * frame.density).toInt(), dot)
            dot.setColor(BLUE); canvas.drawCircle(x.toInt(), y.toInt(), (6.5f * frame.density).toInt(), dot)
        }
    }

    private fun stroke(p: Paint, color: Int, width: Float) = p.apply {
        setColor(color); setStyle(Style.STROKE); setStrokeWidth(width); setStrokeCap(Cap.ROUND); setStrokeJoin(Join.ROUND)
    }

    companion object {
        private const val RED = 0xFFE53935.toInt()
        private const val BLUE = 0xFF0277BD.toInt()
        private const val MARGIN = 60f
    }
}
