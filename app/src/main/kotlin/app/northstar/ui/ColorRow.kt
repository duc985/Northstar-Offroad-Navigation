package app.northstar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.map.TracksLayer

/** Colors offered for tracks, for all of them (Settings › Tracks) and for a single one (track info); 0 = automatic. */
internal val TRACK_COLORS = listOf(0) + TracksLayer.COLORS.toList() + listOf(0xFFD50000.toInt(), 0xFFFF6D00.toInt(), 0xFF212121.toInt())

/** Round color swatches; [autoLabel] (value 0) is the automatic color, e.g. one per file. */
@Composable
internal fun ColorRow(title: String, colors: List<Int>, selected: Int, autoLabel: String?, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (c in colors) {
                val sel = c == selected
                val ring = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Box(
                    Modifier.size(48.dp).border(if (sel) 3.dp else 1.dp, ring, CircleShape).padding(5.dp)
                        .background(if (c == 0) MaterialTheme.colorScheme.surfaceContainerHighest else Color(c), CircleShape)
                        .clickable(role = Role.RadioButton, onClickLabel = if (c == 0) autoLabel else "Color") { onSelect(c) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (c == 0 && autoLabel != null) BasicText(
                        "Auto",
                        // Shrinks with a large system font: the circle doesn't grow.
                        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = MaterialTheme.typography.labelSmall.fontSize, stepSize = 0.5.sp),
                        style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold),
                        maxLines = 1, softWrap = false,
                    )
                }
            }
        }
        if (selected == 0 && autoLabel != null) Text(autoLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}
