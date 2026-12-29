package app.northstar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.northstar.core.gpx.Track
import app.northstar.core.nav.RideTime
import app.northstar.core.units
import app.northstar.screen.PanelButton

/**
 * Figures of a track (surface, climb, fuel, riding time) and its color: ⓘ on the GPX page, a tap on the track on the map.
 * [onRename] (null = no pencil) starts from [title]; [onShow] = "Show on map", in one row with more [buttons] below the figures.
 */
@Composable
internal fun TrackInfoDialog(
    track: Track, load: suspend (Track) -> TrackSummary?, color: Int, onColor: (Int) -> Unit, onShow: () -> Unit,
    title: String? = null, showOnMap: Boolean = true, onRename: ((String) -> Unit)? = null, buttons: @Composable RowScope.() -> Unit = {}, onDismiss: () -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    if (renaming && onRename != null) RenameDialog(title ?: track.name, { renaming = false }) { onRename(it); renaming = false; onDismiss() }
    // Reading the map along the track takes a moment for long tracks: "Analysing …" until then
    val summary by produceState<TrackSummary?>(null, track) {
        value = runCatching { load(track) }.getOrNull() ?: TrackSummary(null, null, null, null, null, 0, RideTime.hours(track.lengthMeters / 1000, null))
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp).widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(track.name.ifBlank { title.orEmpty() }, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(units.longDistance(track.lengthMeters), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (onRename != null) { RoundButton(NorthstarIcons.Edit, "Rename", { renaming = true }); Spacer(Modifier.width(8.dp)) }
                    RoundButton(NorthstarIcons.Close, "Close", onDismiss)
                }
                // Header and buttons stay, tiles and color scroll on a short screen (small phone)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    summary?.let { ProgressTile(track, it.progress) }
                    FigureTiles(summary, null)
                    val auto = if (track.color != null) "As in Settings › Tracks (Auto there: color from the GPX file)" else "As in Settings › Tracks"
                    ColorRow("Color on the map", TRACK_COLORS, color, autoLabel = auto, onColor)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showOnMap) PanelButton("Show on map", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, Modifier.weight(1f), onClick = onShow)
                    buttons()
                }
            }
        }
    }
}
