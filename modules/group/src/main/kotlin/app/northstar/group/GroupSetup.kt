package app.northstar.group

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import app.northstar.core.mesh.ChannelRole
import app.northstar.core.mesh.MeshChannels
import app.northstar.module.ModuleHost
import app.northstar.ui.Button
import app.northstar.ui.Card
import app.northstar.ui.Hint
import app.northstar.ui.TextButton
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/**
 * The group on Settings › LoRa: create one (a channel with its own key on the own node), show it as QR code for the
 * others, join one by scanning or pasting a link, leave it. The group lives on the nodes – no lead needed after the setup.
 */
@Composable
internal fun GroupSetupCard(host: ModuleHost) {
    val context = host.context
    val group by GroupHub.group.collectAsState()
    val work by GroupHub.groupWork.collectAsState()
    val channels by GroupHub.channels.collectAsState()
    // Recomposed with these, so the blocker text follows the connection
    val link by MeshLink.state.collectAsState()
    val known by GroupHub.channelsKnown.collectAsState()
    val demo by GroupHub.demo.collectAsState()
    val blocker = remember(link, known, demo, channels) { GroupHub.groupBlocker() }

    var creating by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var toJoin by remember { mutableStateOf<String?>(null) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { toJoin = it } }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val g = group
            if (g != null) {
                Text("Group “${g.name}”", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (g.role == ChannelRole.PRIMARY) "On your node as its main channel" else "On your node as channel ${g.index} – your other channels stay as they are",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showQr = true }) { Text("Show QR code") }
                    TextButton(onClick = { leaving = true }) { Text("Leave group") }
                }
            } else {
                Text("No group yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    blocker ?: "One rider creates the group, the others join with its QR code",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { GroupHub.clearGroupWork(); creating = true }, enabled = blocker == null) { Text("Create group") }
                    Button(onClick = { GroupHub.clearGroupWork(); scan.launch(scanOptions()) }, enabled = blocker == null) { Text("Scan QR code") }
                    TextButton(onClick = { GroupHub.clearGroupWork(); pasting = true }, enabled = blocker == null) { Text("Paste link") }
                }
                // A group set up in the Meshtastic app: take one of the node's private channels
                for (c in MeshChannels.candidates(channels)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Channel ${c.index} “${c.name}” is on your node", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { GroupHub.useChannel(c) }) { Text("Use as group") }
                    }
                }
            }
            when (val w = work) {
                is GroupWork.Writing -> Text("Writing “${w.name}” to your node …", color = GroupGreen, style = MaterialTheme.typography.bodyMedium)
                is GroupWork.Done -> Text("“${w.name}” is on your node.", color = GroupGreen, style = MaterialTheme.typography.bodyMedium)
                is GroupWork.Failed -> Text(w.reason, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                GroupWork.Idle -> {}
            }
            val warning = (work as? GroupWork.Writing)?.warning ?: (work as? GroupWork.Done)?.warning
            if (warning != null) Text(warning, color = Color(0xFFFFB74D), style = MaterialTheme.typography.bodyMedium)
        }
    }
    Hint("The group is a channel with its own key on every rider's node: it stays after switching off and the next day, nobody has to lead it. Anyone in the group can show the QR code to a latecomer. Riders with only the Meshtastic app scan it there.")

    if (creating) CreateDialog(onDismiss = { creating = false }) { name -> creating = false; GroupHub.createGroup(name) }
    if (pasting) PasteDialog(context, onDismiss = { pasting = false }) { text -> pasting = false; toJoin = text }
    toJoin?.let { text -> JoinDialog(text, onDismiss = { toJoin = null }) { toJoin = null; GroupHub.join(text) } }
    if (showQr) GroupHub.shareLink()?.let { l -> QrDialog(context, group?.name ?: "", l) { showQr = false } }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("Leave “${group?.name}”?") },
        text = { Text("The group channel is removed from your node. To come back, scan the QR code again.") },
        confirmButton = { Button(onClick = { leaving = false; GroupHub.leaveGroup() }) { Text("Leave") } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Cancel") } },
    )
}

private fun scanOptions() = ScanOptions()
    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    .setPrompt("Scan the group's QR code")
    .setBeepEnabled(false)
    .setOrientationLocked(false)

@Composable
private fun CreateDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = MeshChannels.typedName(it) }, label = { Text("Name, e.g. TET Spain") }, singleLine = true)
                Text("Up to 11 letters. Northstar makes a new secret key – only riders with the QR code can read the group.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PasteDialog(context: Context, onDismiss: () -> Unit, onTake: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join with a link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it.take(2048) }, label = { Text("https://meshtastic.org/e/#…") }, maxLines = 3)
                TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.coerceToText(context)?.toString()?.let { text = it.take(2048) }
                }) { Text("Paste") }
            }
        },
        confirmButton = { Button(onClick = { onTake(text) }, enabled = text.isNotBlank()) { Text("Next") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Shows what the link holds before anything is written to the node. */
@Composable
private fun JoinDialog(text: String, onDismiss: () -> Unit, onJoin: () -> Unit) {
    val g = remember(text) { GroupHub.peek(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (g != null) "Join “${g.name}”?" else "No group link") },
        text = {
            Text(
                if (g != null) "Northstar adds the group as a channel to your node. Your other channels stay." +
                    (g.lora?.let { "\nThe group's radio: ${it.regionName}, ${it.presetName}." } ?: "")
                else "This code holds no group – it needs a channel with a name and its own key (like the QR code from “Create group”)."
            )
        },
        confirmButton = { if (g != null) Button(onClick = onJoin) { Text("Join") } else Button(onClick = onDismiss) { Text("OK") } },
        dismissButton = { if (g != null) TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun QrDialog(context: Context, name: String, link: String, onDismiss: () -> Unit) {
    val bitmap = remember(link) { qrBitmap(link) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join “$name”") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Image(bitmap.asImageBitmap(), "QR code of the group", Modifier.size(260.dp), filterQuality = FilterQuality.None)
                }
                Text("Scan in Northstar (Settings › LoRa › Scan QR code) or in the Meshtastic app. Anyone with this code can read the group.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                runCatching { context.startActivity(Intent.createChooser(send, "Share group link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text("Share link") }
        },
    )
}

/** The link as QR code, one pixel per module (scaled up without smoothing); medium error correction for scratched screens. */
private fun qrBitmap(text: String): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2))
    val px = IntArray(m.width * m.height) { i -> if (m.get(i % m.width, i / m.width)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
}
