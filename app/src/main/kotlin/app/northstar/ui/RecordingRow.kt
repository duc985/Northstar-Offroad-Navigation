package app.northstar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.northstar.core.units
import app.northstar.recording.RecordingInfoDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A finished ride recording on the GPX page: name, date and length; a tap or ⓘ opens its figures and the pencil to
 * rename it, "Add to tracks" takes it into the track list (then it can be followed).
 */
@Composable
internal fun RecordingRow(r: RecordingItem, actions: TrackActions) {
    var info by remember(r.file) { mutableStateOf(false) }
    if (info) RecordingInfoDialog(r.file, r.title, { info = false }) { actions.onRenameRecording(r.file, it) }
    val date = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(r.dateMs)) + ", " + units.clock(r.dateMs)
    GpxRow(
        r.title, listOfNotNull(date, r.lengthM?.let { units.longDistance(it) }).joinToString(" · "),
        onClick = { info = true },
        picture = { PictureBox { Icon(NorthstarIcons.Record, null, Modifier.size(20.dp), tint = NorthstarColors.Danger) } },
        buttons = {
            IconButton(onClick = { info = true }) { Icon(NorthstarIcons.Info, "Recording info") }
            FilledTonalButton(
                onClick = { actions.onAddRecording(r.file) }, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(44.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
                border = BorderStroke(1.dp, NorthstarColors.MapCardLine),
            ) { Text("Add to tracks") }
        },
    )
}
