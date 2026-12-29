package app.northstar.ridelog

import androidx.compose.ui.focus.focusRequester
import app.northstar.ui.rememberQuestionFrame
import androidx.compose.foundation.shape.RoundedCornerShape
import app.northstar.ui.framedOnFocus
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.northstar.ui.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.northstar.module.ModuleHost
import app.northstar.module.ReplayStep
import app.northstar.module.rememberSaveAs
import app.northstar.module.shareFile
import app.northstar.ui.Card
import app.northstar.ui.DangerButton
import app.northstar.ui.Divider
import app.northstar.ui.Hint
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SectionTitle
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MIME = "application/x-ndjson"
private val SPEEDS = listOf(1, 5, 20)

/** Module page: what is logged, and the log files (one per day) to share, save or delete. */
@Composable
internal fun RideLogPage(host: ModuleHost) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val replaying by host.replaying.collectAsState()
    // Kept while Northstar runs – the page is left and opened again between replays
    var speed by remember { mutableIntStateOf(RideLogModule.replaySpeed) }
    var version by remember { mutableIntStateOf(0) }
    val files by produceState<List<Pair<File, Long>>?>(null, version) {
        value = withContext(Dispatchers.IO) { RideLog.list(context).map { it to it.length() } }
    }
    val saveAs = rememberSaveAs(MIME)

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Hint(
            "Logs every GPS fix with the track matching, once a minute battery, temperature and memory, and how " +
                "smoothly the screen was drawn – one file per day, the last 30 days are kept, together with a copy " +
                "of each followed track (for replaying a ride). " +
                "Folder: Android/data/${context.packageName}/files/ridelog – reachable over USB, not by other apps. " +
                "The files contain your positions: share them only with whom you trust.",
        )
        SectionTitle("Replay")
        Hint("Plays a logged ride on the map instead of GPS, following the track that was followed then. " +
            "Close the menu to watch: the bar on the map jumps to any point of the ride and changes the speed. " +
            "GPS returns when the ride ends or with Stop. Replays are not logged.")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Speed", style = MaterialTheme.typography.bodyLarge)
            for (s in SPEEDS) FilterChip(selected = speed == s, onClick = { speed = s; RideLogModule.replaySpeed = s }, label = { Text("$s×") }, modifier = Modifier.framedOnFocus(RoundedCornerShape(8.dp)))
        }
        if (replaying) Button(onClick = { host.stopReplay() }) { Text("Stop replay") }
        val list = files ?: return@Column
        if (list.isEmpty()) { Hint("Nothing logged yet – the log fills while GPS is running."); return@Column }
        SectionTitle("Log files · ${list.size} · ${size(list.sumOf { it.second })}")
        Card {
            list.forEachIndexed { i, (f, bytes) ->
                if (i > 0) Divider()
                LogRow(f, bytes,
                    onReplay = {
                        scope.launch {
                            val steps = withContext(Dispatchers.IO) { runCatching { RideLogSteps.read(f) }.getOrNull() }
                            if (steps == null) Toast.makeText(context, "This log can't be read", Toast.LENGTH_SHORT).show()
                            else if (steps.none { it is ReplayStep.Fix }) Toast.makeText(context, "No positions in this log", Toast.LENGTH_SHORT).show()
                            else host.replay(steps, speed.toDouble())
                        }
                    },
                    onShare = { shareFile(context, f, "${context.packageName}.ridelog", MIME, "Share debug log") },
                    onSave = { saveAs(f) },
                    onDelete = { f.delete(); version++ },
                )
            }
        }
    }
}

@Composable
private fun LogRow(f: File, bytes: Long, onReplay: () -> Unit, onShare: () -> Unit, onSave: () -> Unit, onDelete: () -> Unit) {
    var confirm by remember(f) { mutableStateOf(false) }
    val frame = rememberQuestionFrame(confirm) { confirm = false }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(f.nameWithoutExtension.removePrefix("ride-log_"), style = MaterialTheme.typography.bodyLarge)
            Text(size(bytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (confirm) {
            TextButton(onClick = { confirm = false }, modifier = Modifier.focusRequester(frame.no)) { Text("Cancel") }
            DangerButton("Delete", onClick = onDelete)
        } else {
            IconButton(onClick = onReplay) { Icon(NorthstarIcons.Play, "Replay ride") }
            IconButton(onClick = onShare) { Icon(NorthstarIcons.Share, "Share") }
            IconButton(onClick = onSave) { Icon(NorthstarIcons.Save, "Save as …") }
            IconButton(onClick = { confirm = true }, modifier = Modifier.focusRequester(frame.asked)) { Icon(NorthstarIcons.Delete, "Delete log", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

private fun size(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1e6)
    else -> String.format(Locale.US, "%d kB", (bytes + 999) / 1000)
}
