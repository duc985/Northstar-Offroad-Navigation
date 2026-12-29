package app.northstar.ui

import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import app.northstar.core.gpx.PoiSymbols
import app.northstar.core.gpx.Waypoint
import app.northstar.map.PoiIcons

/**
 * One saved POI on the GPX page, laid out like a track ([GpxRow]): a tap shows it on the map, a tap on the symbol or
 * the pencil changes symbol and name ([PoiEditDialog]), the bin deletes only this POI (asked first), the eye shows or
 * hides only this one, the ⓘ tells its address ([PoiInfoDialog]). The symbol has the [color] it has on the map.
 */
@Composable
internal fun PoiRow(
    w: Waypoint, shown: Boolean, color: Int, onInfo: suspend (Waypoint) -> PoiFacts,
    onShow: () -> Unit, onVisible: (Boolean) -> Unit, onChange: (Waypoint) -> Unit, onDelete: () -> Unit,
) {
    var confirm by remember(w) { mutableStateOf(false) }
    val frame = rememberQuestionFrame(confirm) { confirm = false }
    var editing by remember(w) { mutableStateOf(false) }
    var info by remember(w) { mutableStateOf(false) }
    if (info) PoiInfoDialog(w, onInfo) { info = false }
    val icon = remember(w.sym, color) { PoiIcons().androidBitmap(PoiSymbols.kind(w.sym), PoiSymbols.namedColor(w.sym) ?: color, 72).asImageBitmap() }
    val name = w.name?.replace('_', ' ') ?: coords(w.lat, w.lon)
    if (editing) PoiEditDialog(w, color, { editing = false }) { editing = false; onChange(it) }
    GpxRow(
        name, w.description, onShow,
        picture = { PictureBox({ editing = true }, "Change symbol") { Image(icon, "Symbol", Modifier.size(34.dp).alpha(if (shown) 1f else 0.4f)) } },
        buttons = {
            IconButton(onClick = { editing = true }) { Icon(NorthstarIcons.Edit, "Edit POI", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(onClick = { confirm = true }, modifier = Modifier.focusRequester(frame.asked)) { Icon(NorthstarIcons.Delete, "Delete POI", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.width(20.dp)) // a glove must not hit the bin instead of the eye
            VisibilityButton(if (shown) ToggleableState.On else ToggleableState.Off) { onVisible(!shown) }
            IconButton(onClick = { info = true }) { Icon(NorthstarIcons.Info, "POI info") }
        },
        below = { DeleteQuestion(confirm, frame, name, { confirm = false }) { confirm = false; onDelete() } },
    )
}