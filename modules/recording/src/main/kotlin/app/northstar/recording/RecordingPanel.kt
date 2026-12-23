package app.northstar.recording

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.units
import app.northstar.module.ModuleHost
import app.northstar.ui.Button
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The panel closes after this long untouched. */
private const val PANEL_OPEN_MS = 15_000L
/** Room three buttons in a row need; on narrower maps (dashboard, portrait) the waypoint gets its own row. */
private val THREE_IN_A_ROW = 520.dp
private val DarkButton = Color(0xFF263238)

/** The panel is open (record button in the bar while a recording runs). */
internal val panelOpen = MutableStateFlow(false)

/** Over the map while recording: distance so far and pause / finish / add waypoint as large buttons for gloves. */
@Composable
internal fun RecordingMapPanel(host: ModuleHost) {
    val open by panelOpen.collectAsState()
    val recording by TrackRecorder.recording.collectAsState()
    if (!open || !recording) return
    val paused by TrackRecorder.paused.collectAsState()
    val failed by remember { TrackRecorder.stats.map { it?.failed == true }.distinctUntilChanged() }.collectAsState(false)
    var finishing by remember { mutableStateOf(false) }
    LaunchedEffect(paused, finishing) { delay(PANEL_OPEN_MS); panelOpen.value = false }
    RecordingControls(
        paused, finishing, failed && !paused,
        onPause = { TrackRecorder.setPaused(!paused); if (paused) host.startGps() },
        onFinish = { finishing = true },
        onWaypoint = {
            val name = TrackRecorder.addWaypoint()
            val text = when {
                name != null -> "Waypoint added: $name"
                TrackRecorder.stats.value?.failed == true -> "Storage full? Waypoint not added"
                else -> "No GPS position – waypoint not added"
            }
            Toast.makeText(host.context, text, Toast.LENGTH_SHORT).show()
            host.redrawMap()
            if (name != null) panelOpen.value = false
        },
        onConfirm = { finishRecording(host) },
        onCancel = { finishing = false },
        onClose = { panelOpen.value = false },
    )
}

/** Stops and saves the recording and says so. */
internal fun finishRecording(host: ModuleHost) {
    panelOpen.value = false
    val failed = TrackRecorder.stats.value?.failed == true
    val saved = TrackRecorder.stop() != null
    host.redrawMap()
    Toast.makeText(host.context, if (!saved) NOTHING_YET else if (failed) SAVED_SO_FAR else SAVED, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun RecordingControls(
    paused: Boolean, finishing: Boolean, failed: Boolean,
    onPause: () -> Unit, onFinish: () -> Unit, onWaypoint: () -> Unit, onConfirm: () -> Unit, onCancel: () -> Unit, onClose: () -> Unit,
) {
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth()
            .background(NorthstarColors.Night.copy(alpha = 0.94f), RoundedCornerShape(20.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val color = if (paused || failed) NorthstarColors.Warn else RecordRed
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (paused) NorthstarIcons.Pause else NorthstarIcons.Record, null, Modifier.size(14.dp), tint = color)
                    Spacer(Modifier.width(6.dp))
                    Text(if (paused) "Paused" else if (failed) STORAGE_FULL else "Recording", color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                RecordedDistance()
            }
            Box(
                Modifier.size(56.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Close", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(NorthstarIcons.Close, "Close", tint = Color.White) }
        }
        if (finishing) {
            Text("Stop and save the recording?", color = Color.White, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelAction(null, "Cancel", onClick = onCancel)
                PanelAction(NorthstarIcons.Flag, "Finish", RecordRed, NorthstarColors.Night, onClick = onConfirm)
            }
        } else BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= THREE_IN_A_ROW
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (paused) PanelAction(NorthstarIcons.Play, "Resume", NorthstarColors.Warn, NorthstarColors.Night, onClick = onPause)
                    else PanelAction(NorthstarIcons.Pause, "Pause", iconColor = NorthstarColors.Warn, onClick = onPause)
                    PanelAction(NorthstarIcons.Flag, "Finish", iconColor = FinishGreen, onClick = onFinish)
                    if (wide) PanelAction(NorthstarIcons.Pin, "Add waypoint", iconColor = WaypointBlue, onClick = onWaypoint)
                }
                if (!wide) Row { PanelAction(NorthstarIcons.Pin, "Add waypoint", iconColor = WaypointBlue, onClick = onWaypoint) }
            }
        }
    }
}

/** On its own: only this line changes with every recorded point. */
@Composable
private fun RecordedDistance() {
    val stats by TrackRecorder.stats.collectAsState()
    val text = stats?.let { if (it.resuming) "continuing …" else units.distance(it.distanceM, 1) }.orEmpty()
    Text(text, color = Color.White, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable
private fun RowScope.PanelAction(
    icon: ImageVector?, text: String, color: Color = DarkButton, content: Color = Color.White, iconColor: Color = content, onClick: () -> Unit,
) = Button(
    onClick = onClick, shape = RoundedCornerShape(14.dp),
    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = content),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    modifier = Modifier.weight(1f).height(68.dp),
) {
    if (icon != null) { Icon(icon, null, Modifier.size(26.dp), tint = iconColor); Spacer(Modifier.width(8.dp)) }
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

private val FinishGreen = Color(0xFF7CD992)
internal val WaypointBlue = Color(0xFF6EC6FF)
