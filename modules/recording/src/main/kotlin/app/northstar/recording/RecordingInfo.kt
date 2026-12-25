package app.northstar.recording

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.northstar.core.gpx.RecordingStats
import app.northstar.core.units
import app.northstar.ui.FigureLabel
import app.northstar.ui.FigureNote
import app.northstar.ui.FigureValue
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.RenameDialog
import app.northstar.ui.RoundButton
import app.northstar.ui.Sparkline
import app.northstar.ui.Tile
import app.northstar.ui.TileGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ⓘ of a finished recording: when, how far, how long, how fast and how high; the pencil gives it a new name. */
@Composable
fun RecordingInfoDialog(file: File, title: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    if (renaming) RenameDialog(title, { renaming = false }) { renaming = false; onDismiss(); onRename(it) }
    // A long ride takes a moment to read
    val read by produceState<Result<RecordingStats>?>(null, file) { value = withContext(Dispatchers.IO) { runCatching { TrackRecorder.info(file) } } }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val stats = read?.getOrNull()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        period(stats)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    RoundButton(NorthstarIcons.Edit, "Rename") { renaming = true }
                    Spacer(Modifier.width(8.dp))
                    RoundButton(NorthstarIcons.Close, "Close", onDismiss)
                }
                // Header stays, the tiles scroll on a short screen
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    when {
                        read == null -> Hint("Reading the recording …")
                        stats == null -> Hint("This recording can't be read.")
                        else -> StatsTiles(stats)
                    }
                }
            }
        }
    }
}

/** "25 Dec 2026, 10:15 – 14:30", with a second date if the ride ended on another day. */
private fun period(s: RecordingStats?): String? {
    val start = s?.startMs ?: return null
    val end = s.endMs ?: return null
    val day = SimpleDateFormat("d MMM yyyy", Locale.US)
    val from = day.format(Date(start)); val to = day.format(Date(end))
    return "$from, ${units.clock(start)} – " + (if (to == from) "" else "$to, ") + units.clock(end)
}

@Composable
private fun StatsTiles(s: RecordingStats) {
    val tiles = buildList<@Composable () -> Unit> {
        add {
            FigureLabel(NorthstarIcons.Route, "Distance")
            FigureValue(units.longDistanceNumber(s.lengthM), units.distanceUnit)
            if (s.waypoints > 0) FigureNote("${s.waypoints} waypoint" + if (s.waypoints == 1) "" else "s")
        }
        if (s.startMs != null) add {
            FigureLabel(NorthstarIcons.Clock, "Riding time")
            FigureValue(hours(s.movingMs), "h")
            FigureNote("breaks\u00A0${hours(s.breakMs)}\u00A0h · total\u00A0${hours(s.totalMs)}\u00A0h")
        }
        s.averageSpeedMps?.let { average ->
            add {
                FigureLabel(NorthstarIcons.Speed, "Average speed")
                FigureValue("${units.speed(average)}", units.speedUnit)
                FigureNote(listOfNotNull("without breaks", s.topSpeedMps?.let { "top\u00A0${units.speed(it)}\u00A0${units.speedUnit}" }).joinToString(" · "))
            }
        }
        s.upM?.let { up ->
            add {
                FigureLabel(NorthstarIcons.Terrain, "Climb")
                FigureValue("↑ ${units.height(up)}", units.heightUnit)
                if (s.profile.size >= 3) Sparkline(s.profile)
                FigureNote(listOfNotNull(s.downM?.let { "↓\u00A0${height(it)}" }, s.maxM?.let { "top\u00A0${height(it)}" }).joinToString(" · "))
            }
        }
    }
    TileGrid(tiles) { content, m -> Tile(m.heightIn(min = 104.dp)) { content() } }
}

/** Non-breaking: a narrow tile wraps between the figures, not between a figure and its unit. */
private fun height(m: Double) = "${units.height(m)}\u00A0${units.heightUnit}"

/** "3:05" */
private fun hours(ms: Long): String = (ms / 60_000).let { "%d:%02d".format(Locale.US, it / 60, it % 60) }
