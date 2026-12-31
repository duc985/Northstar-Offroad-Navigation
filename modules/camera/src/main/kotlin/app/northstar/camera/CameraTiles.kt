package app.northstar.camera

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.camera.CameraPhase
import app.northstar.core.camera.CameraView
import app.northstar.core.camera.PairedCamera
import app.northstar.core.camera.recordingTime
import app.northstar.ui.NorthstarColors
import app.northstar.ui.depth
import app.northstar.ui.framedOnFocus
import kotlinx.coroutines.delay

private val TileCorner = 16.dp
private val TileWidth = 180.dp
internal const val LOW_BATTERY = 20

/** A tile per camera that is not hidden ([CameraHub.hidden]); nothing at all without one or with "Show on map" off. */
@Composable
internal fun CameraTiles(sideBySide: Boolean, modifier: Modifier) {
    val all by CameraHub.cameras.collectAsState()
    val hidden by CameraHub.hidden.collectAsState()
    val cameras = all.filter { it.address !in hidden }
    val views by CameraHub.views.collectAsState()
    val shown by CameraHub.onMap.collectAsState()
    if (!shown || cameras.isEmpty()) return
    if (!sideBySide) Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (c in cameras) CameraTile(c, views[c.address] ?: CameraView(), Modifier.fillMaxWidth())
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in cameras.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in row) CameraTile(c, views[c.address] ?: CameraView(), Modifier.weight(1f, fill = false).widthIn(max = TileWidth).fillMaxWidth())
        }
    }
}

/** All of the tile is the button: gloves need the room. */
@Composable
internal fun CameraTile(camera: PairedCamera, view: CameraView, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(TileCorner)
    val red = view.phase == CameraPhase.RECORDING || view.phase == CameraPhase.STOPPING
    val lost = view.phase == CameraPhase.UNKNOWN || view.phase == CameraPhase.LOOKING
    val fill = if (red) Color(0xFFB3201A) else if (lost) Color(0xF03A474D) else NorthstarColors.MapCard
    val action = when (view.phase) {
        CameraPhase.RECORDING -> "stop recording"
        CameraPhase.UNKNOWN -> "ask the camera"
        CameraPhase.WAKING, CameraPhase.STARTING -> "cancel"
        CameraPhase.STOPPING, CameraPhase.LOOKING -> "wait"
        else -> "start recording"
    }
    Surface(
        onClick = { CameraHub.tap(camera.address) }, shape = shape, color = Color.Transparent, contentColor = Color.White,
        modifier = modifier.depth(shape, fill, if (red) Color(0x40FFFFFF) else NorthstarColors.MapCardLine).then(if (lost) Modifier.dashedEdge() else Modifier)
            .framedOnFocus(shape).semantics { contentDescription = "${camera.label}: ${text(view.phase)}, $action" },
    ) {
        Row(Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            RecordSymbol(view.phase)
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                val battery = view.battery ?: camera.battery
                Text(camera.label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                when {
                    view.phase == CameraPhase.READY && battery != null -> BatteryLevel(battery, 17)
                    // On a narrow tile the battery gives way to the time, whole or not at all
                    view.phase == CameraPhase.RECORDING -> FlowRow(maxLines = 1, itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(recordedFor(view), fontSize = 15.sp, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
                        BatteryLevel(battery, 11, onRed = true)
                    }
                    else -> Big(text(view.phase))
                }
            }
        }
    }
}

private fun text(p: CameraPhase) = when (p) {
    CameraPhase.READY -> "ready"
    CameraPhase.WAKING -> "waking …"
    CameraPhase.STARTING -> "starting …"
    CameraPhase.RECORDING -> "recording"
    CameraPhase.STOPPING -> "stopping …"
    CameraPhase.LOOKING -> "looking …"
    CameraPhase.UNKNOWN -> "unknown"
    CameraPhase.UNREACHABLE -> "not reachable"
    CameraPhase.SILENT -> "restart camera"
    CameraPhase.NOT_STARTED -> "not recording"
}

@Composable
private fun recordedFor(v: CameraView): String {
    val since = v.sinceMs ?: return "recording"
    val now by produceState(SystemClock.elapsedRealtime(), since) { while (true) { value = SystemClock.elapsedRealtime(); delay(1_000 - (value - since).mod(1_000L)) } }
    return recordingTime(now - since)
}

/** Fits beside the symbol also with a large system font. */
@Composable
private fun Big(s: String) = BasicText(
    s, style = MaterialTheme.typography.titleMedium.copy(color = Color.White, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 17.sp, stepSize = 0.5.sp),
)

@Composable
private fun RecordSymbol(p: CameraPhase) {
    val field = RoundedCornerShape(12.dp)
    val red = p == CameraPhase.RECORDING
    Box(Modifier.size(48.dp).background(if (red) Color.White else NorthstarColors.Inset, field), contentAlignment = Alignment.Center) {
        when (p) {
            CameraPhase.RECORDING -> Box(Modifier.size(20.dp).background(RecordRed, RoundedCornerShape(4.dp)))
            CameraPhase.READY -> Box(Modifier.size(32.dp).border(2.5.dp, Color.White, CircleShape).padding(5.dp).background(Color(0xFFFF5B4D), CircleShape))
            CameraPhase.UNKNOWN -> Text("?", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            CameraPhase.UNREACHABLE, CameraPhase.SILENT, CameraPhase.NOT_STARTED -> Text("!", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = NorthstarColors.Warn)
            else -> CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, trackColor = Color(0x55FFFFFF), strokeWidth = 3.dp)
        }
    }
}

/** Battery symbol filled to its level with the figure; yellow from [LOW_BATTERY] on. */
@Composable
internal fun BatteryLevel(percent: Int?, size: Int, onRed: Boolean = false) {
    if (percent == null) return
    val color = if (percent <= LOW_BATTERY) (if (onRed) Color(0xFFFFE082) else NorthstarColors.Warn) else Color.White
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val h = (size * 0.68f).dp
        Box(Modifier.width(h * 1.9f).height(h).drawBehind {
            val line = 1.5.dp.toPx(); val cap = this.size.width * 0.1f
            val body = Size(this.size.width - cap, this.size.height)
            drawRoundRect(color, Offset(line / 2, line / 2), Size(body.width - line, body.height - line), CornerRadius(2.dp.toPx()), Stroke(line))
            drawRect(color, Offset(body.width, body.height * 0.3f), Size(cap, body.height * 0.4f))
            val pad = line * 1.8f
            drawRect(color, Offset(pad, pad), Size((body.width - 2 * pad) * percent / 100f, body.height - 2 * pad))
        })
        Text("$percent%", fontSize = size.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
    }
}

private fun Modifier.dashedEdge() = drawBehind {
    val w = 1.5.dp.toPx(); val r = TileCorner.toPx()
    drawRoundRect(Color(0xCCFFFFFF), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r), Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * w, 3 * w))))
}
