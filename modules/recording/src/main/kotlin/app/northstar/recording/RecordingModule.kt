package app.northstar.recording

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.northstar.core.nav.GpsFix
import app.northstar.module.NorthstarModule
import app.northstar.module.MapFrame
import app.northstar.module.MapButton
import app.northstar.module.MapOverlay
import app.northstar.module.ModuleHost
import app.northstar.module.StatusChip
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.graphics.Cap
import org.mapsforge.core.graphics.Join
import org.mapsforge.core.graphics.Paint
import org.mapsforge.core.graphics.Style
import java.util.Locale

val RecordRed = Color(0xFFFF6B5E)

/**
 * Module "Ride recording": records the ridden track as GPX (also with the screen off), shows it as a
 * red line on the map, lists finished recordings for sharing, saving or adding as a track.
 */
object RecordingModule : NorthstarModule() {
    override val id = "recording"
    override val title = "Ride recording"
    override val description = "Records the ridden track as GPX – share, save or follow it later"
    override val icon = NorthstarIcons.Record

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var host: ModuleHost? = null

    override fun onEnable(host: ModuleHost) {
        this.host = host
        TrackRecorder.recordSimulated = host.debugBuild
        TrackRecorder.init(host.context)
        host.redrawMap()
    }

    override fun onDisable() {
        TrackRecorder.stop()
    }

    override fun disableWarning(): String? =
        if (TrackRecorder.recording.value) "A recording is running. Switching it off stops it and saves what was recorded." else null

    // A replayed ride (ride log) is not ridden now – not even in debug builds, which record simulated rides
    override fun onFix(fix: GpsFix) { if (host?.replaying?.value != true) TrackRecorder.onFix(fix) }

    override val statusChip: StateFlow<StatusChip?> = TrackRecorder.recording
        .map { if (it) StatusChip("● REC", RecordRed) else null }
        .stateIn(scope, SharingStarted.Eagerly, null)

    // Updated every 100 m
    override val notificationText: StateFlow<String?> = TrackRecorder.stats
        .map { s -> s?.let { if (it.resuming) "Recording ride" else "Recording ride · " + String.format(Locale.US, "%.1f km", it.distanceM / 1000) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override val keepsGpsRunning: StateFlow<Boolean> = TrackRecorder.recording

    /** Start/stop in the button bar on the map; stopping is confirmed first (gloves). */
    override val mapButton: StateFlow<MapButton?> = TrackRecorder.recording
        .map { if (it) MapButton(NorthstarIcons.Stop, "Stop recording", RecordRed, confirm = "Stop and save the recording?") else MapButton(NorthstarIcons.Record, "Record ride", null) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override fun onMapButton() {
        val host = host ?: return
        val text = if (TrackRecorder.recording.value) { if (TrackRecorder.stop() != null) SAVED else NOTHING_YET } else {
            TrackRecorder.start(); host.startGps()
            if (TrackRecorder.recording.value) "Recording started" else "Can't start the recording"
        }
        host.redrawMap()
        android.widget.Toast.makeText(host.context, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    override val mapOverlay: MapOverlay = BreadcrumbOverlay()

    @Composable
    override fun MenuCard(host: ModuleHost) = RecordingCard(host)

    @Composable
    override fun Page(host: ModuleHost) = RecordingPage(host)
}

/** The recorded ride as a thin red line with a white edge. */
private class BreadcrumbOverlay : MapOverlay {
    private var casing: Paint? = null
    private var line: Paint? = null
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
    }

    private fun stroke(p: Paint, color: Int, width: Float) = p.apply {
        setColor(color); setStyle(Style.STROKE); setStrokeWidth(width); setStrokeCap(Cap.ROUND); setStrokeJoin(Join.ROUND)
    }

    companion object {
        private const val RED = 0xFFE53935.toInt()
        private const val MARGIN = 60f
    }
}
