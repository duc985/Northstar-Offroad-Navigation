package app.northstar.crash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.screen.Banner
import app.northstar.screen.ToolDialog
import app.northstar.screen.ToolHint
import app.northstar.screen.shareText
import app.northstar.ui.Button
import app.northstar.ui.DangerButton
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.OutlinedButton
import kotlinx.coroutines.delay

/** The hint on the map goes away by itself: after a crash on the road the rider needs the map, not a question. */
private const val BANNER_VISIBLE_MS = 60_000L

/** On the map after a crash, once: the way to the report. Later it is found in Settings › System. */
@Composable
internal fun CrashBanner() {
    val unseen by CrashLog.unseen.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    if (unseen) {
        LaunchedEffect(Unit) { delay(BANNER_VISIBLE_MS); CrashLog.markSeen() }
        Banner("Northstar crashed last time", "Report", color = Color(0xF0263238), onClose = { CrashLog.markSeen() }) { open = true; CrashLog.markSeen() }
    }
    if (open) CrashDialog { open = false }
}

/** The report to read, copy, share or delete. Closes by itself when there is none (any more). */
@Composable
internal fun CrashDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report by CrashLog.report.collectAsState()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val text = report
    if (text == null) { LaunchedEffect(Unit) { onDismiss() }; return }
    ToolDialog("Crash report", onDismiss, scroll = false) {
        ToolHint("Stays on this device until you share or delete it. It names the version, the device and the place in the program, not your position, tracks or destinations.")
        Text(
            text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(12.dp))
                .verticalScroll(rememberScrollState()).padding(12.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val size = Modifier.heightIn(min = 56.dp)
            if (confirm) {
                OutlinedButton(onClick = { confirm = false }, modifier = size) { Text("Cancel") }
                Row(size) { DangerButton("Delete report") { CrashLog.delete() } }
            } else {
                Button(onClick = { shareText(context, text, "Share crash report") }, modifier = size) {
                    Icon(NorthstarIcons.Share, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Share")
                }
                OutlinedButton(onClick = { copy(context, text) }, modifier = size) { Text("Copy") }
                OutlinedButton(onClick = { confirm = true }, modifier = size) { Text("Delete") }
            }
        }
    }
}

/** For the bug report form in the browser. */
private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Northstar crash report", text))
    // From Android 13 on the system shows by itself what was copied
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
