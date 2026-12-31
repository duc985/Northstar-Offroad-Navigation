package app.northstar.recording

import android.content.Context
import androidx.compose.ui.focus.focusRequester
import app.northstar.ui.rememberQuestionFrame
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.northstar.ui.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import app.northstar.ui.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.northstar.ui.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.northstar.module.ModuleHost
import app.northstar.module.rememberSaveAs
import app.northstar.module.shareFile
import app.northstar.ui.Card
import app.northstar.ui.DangerButton
import app.northstar.ui.Divider
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SectionTitle
import app.northstar.core.units
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal const val SAVED = "Recording saved (original + cleaned)"
internal const val NOTHING_YET = "Nothing recorded yet – discarded"
internal const val SAVED_SO_FAR = "Storage full – saved is what was recorded before"
internal const val STORAGE_FULL = "Not recording – storage full?"

/** Starts a recording, or says that there is no room for one. */
internal fun startRecording(host: ModuleHost): Boolean {
    if (!TrackRecorder.start()) {
        Toast.makeText(host.context, "Can't record – storage full?", Toast.LENGTH_LONG).show()
        return false
    }
    host.startGps(); host.redrawMap()
    return true
}

/** A finished ride recording in the list. */
private class RecordingFile(val file: File, val title: String, val lengthM: Double, val modifiedMs: Long)

/**
 * Start/stop – on the menu start page and on the module page. [idleTitle]: on the module page the page
 * header already says "Ride recording".
 */
@Composable
internal fun RecordingCard(host: ModuleHost, idleTitle: String = "Ride recording") {
    val c by TrackRecorder.stats.collectAsState()
    val paused by TrackRecorder.paused.collectAsState()
    // Clock for the duration (only while recording)
    val nowMs by produceState(System.currentTimeMillis(), c != null) {
        while (c != null) { value = System.currentTimeMillis(); delay(1000) }
    }
    Card {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val s = c
                if (s == null) {
                    Text(idleTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Records the ridden track as GPX – also with the screen off",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val failed = s.failed && !paused
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val color = if (paused || failed) NorthstarColors.Warn else RecordRed
                        Icon(if (paused) NorthstarIcons.Pause else NorthstarIcons.Record, null, tint = color, modifier = Modifier.size(14.dp))
                        Text(if (paused) " Paused" else if (failed) " Not recording" else " Recording", style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        if (s.resuming) "continuing …"
                        else if (failed) "Can't write – storage full? ${units.distance(s.distanceM, 1)} are saved, it goes on as soon as there is space."
                        else "${units.distance(s.distanceM, 1)} · ${duration(nowMs - s.startedAtMs)}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (c == null) {
                Button(
                    onClick = { startRecording(host) },
                    colors = ButtonDefaults.buttonColors(containerColor = RecordRed, contentColor = NorthstarColors.Night),
                ) {
                    Icon(NorthstarIcons.Record, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); Text("Start")
                }
            } else {
                Button(onClick = { finishRecording(host) }) {
                    Icon(NorthstarIcons.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Stop")
                }
            }
        }
    }
}

/** Module page: start/stop and the finished recordings. */
@Composable
internal fun RecordingPage(host: ModuleHost) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recording by TrackRecorder.recording.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    val files by produceState<List<RecordingFile>?>(null, version, recording) {
        value = withContext(Dispatchers.IO) {
            TrackRecorder.list(context).map { f -> RecordingFile(f, TrackRecorder.title(f), runCatching { TrackRecorder.lengthM(context, f) }.getOrDefault(0.0), f.lastModified()) }
        }
    }
    val saveAs = rememberSaveAs("application/gpx+xml")
    val actions = RowActions(
        share = { f -> shareRecording(context, f) },
        save = saveAs,
        addAsTrack = { f ->
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { host.addTrack(f) } }
                r.onSuccess { Toast.makeText(context, "Added to the tracks: $it", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, "Could not add: ${it.message}", Toast.LENGTH_LONG).show() }
            }
        },
        delete = { f -> TrackRecorder.delete(context, f); version++ },
        rename = { f, title ->
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { TrackRecorder.rename(context, f, title) } }
                    .onSuccess { Toast.makeText(context, "Renamed: $title", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, "Can't rename: ${it.message?.take(60)}", Toast.LENGTH_LONG).show() }
                version++
            }
        },
    )

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RecordingCard(host, idleTitle = "Not recording")
        val list = files ?: return@Column
        if (list.isEmpty()) {
            Hint("No recordings yet. A recording continues in the background and after a restart until you stop it. Saved are the original and a copy “clean” without GPS jumps.")
            return@Column
        }
        SectionTitle("Recordings · ${list.size} · ${units.longDistance(list.sumOf { it.lengthM })}")
        Card {
            list.forEachIndexed { i, r ->
                if (i > 0) Divider()
                RecordingRow(r, actions)
            }
        }
    }
}

private class RowActions(
    val share: (File) -> Unit,
    val save: (File) -> Unit,
    val addAsTrack: (File) -> Unit,
    val delete: (File) -> Unit,
    val rename: (File, String) -> Unit,
)

/** Hands a recording to another app or device (Quick Share, messenger, email). */
internal fun shareRecording(context: Context, file: File) =
    shareFile(context, file, "${context.packageName}.files", "application/gpx+xml", "Share recording")

@Composable
private fun RecordingRow(r: RecordingFile, actions: RowActions) {
    var confirmDelete by remember(r.file) { mutableStateOf(false) }
    val frame = rememberQuestionFrame(confirmDelete) { confirmDelete = false }
    var info by remember(r.file) { mutableStateOf(false) }
    if (info) RecordingInfoDialog(r.file, r.title, { info = false }) { actions.rename(r.file, it) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${units.longDistance(r.lengthM)} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.modifiedMs))}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { info = true }) { Icon(NorthstarIcons.Info, "Recording info") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (confirmDelete) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { confirmDelete = false }, modifier = Modifier.focusRequester(frame.no)) { Text("Cancel") }
                DangerButton("Delete") { actions.delete(r.file) }
            } else {
                TextButton(onClick = { actions.addAsTrack(r.file) }) { Text("Add as track") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { actions.share(r.file) }) { Icon(NorthstarIcons.Share, "Share") }
                IconButton(onClick = { actions.save(r.file) }) { Icon(NorthstarIcons.Save, "Save as …") }
                IconButton(onClick = { confirmDelete = true }, modifier = Modifier.focusRequester(frame.asked)) {
                    Icon(NorthstarIcons.Delete, "Delete recording", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun duration(ms: Long): String {
    val min = (ms / 60_000).coerceAtLeast(0)
    return "%d:%02d h".format(Locale.US, min / 60, min % 60)
}
