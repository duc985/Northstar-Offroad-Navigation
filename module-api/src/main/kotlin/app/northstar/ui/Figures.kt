package app.northstar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// What a tile with a figure is made of (ⓘ of a track and of a recording): label, number, note, small chart.

/** Large numbers on the map: Inter display, digits of equal width (no jumping while they change). */
val MapNumber = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum")

/** Heading of a figure tile. */
@Composable
fun FigureLabel(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
    }
}

/** The large number of a figure tile with its unit. */
@Composable
fun FigureValue(value: String, unit: String) {
    // One text on one line: as two texts in a row, a narrow tile put the unit on a line of its own. Too wide for
    // the tile, the figure gets smaller (Compose's auto-size is not used: the tile rows are sized by intrinsics,
    // which it does not report right).
    val unitStyle = MaterialTheme.typography.bodyMedium.toSpanStyle().copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    var size by remember(value, unit) { mutableStateOf(24.sp) }
    Text(
        buildAnnotatedString { append(value); withStyle(unitStyle) { append(" $unit") } },
        style = MapNumber, fontSize = size, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp),
        onTextLayout = { if (it.hasVisualOverflow && size.value > 16f) size = (size.value - 2f).sp },
    )
}

/** Small print below the number. */
@Composable
fun FigureNote(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
    )
}

/** Small line chart, e.g. the elevation along a track. */
@Composable
fun Sparkline(values: List<Double>) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(24.dp).padding(top = 6.dp)) {
        val min = values.min(); val span = (values.max() - min).coerceAtLeast(50.0)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = (size.height - (v - min) / span * size.height).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
