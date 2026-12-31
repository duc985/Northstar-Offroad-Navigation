package app.northstar.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp

/** One line, smaller where it would be wider than [room]. */
@Composable
internal fun FitText(text: String, color: Color, style: TextStyle, room: Dp) {
    val measurer = rememberTextMeasurer()
    val base = LocalTextStyle.current.merge(style)
    val px = with(LocalDensity.current) { room.toPx() }
    fun sized(k: Float) = base.copy(fontSize = style.fontSize * k)
    val k = shrinkToFit { k -> measurer.measure(text, sized(k), softWrap = false, maxLines = 1).size.width + 1 <= px }
    Text(text, color = color, style = sized(k), maxLines = 1, softWrap = false)
}

/** Never so small that it can't be read while riding; a word still longer than that is broken after all. */
private const val SMALLEST_NAME = 0.7f

/** A name in up to [maxLines] lines, smaller where its longest word would be broken ("Tankstell / e"). */
@Composable
internal fun FitName(text: String, color: Color, style: TextStyle, maxLines: Int, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    val measurer = rememberTextMeasurer()
    val base = LocalTextStyle.current.merge(style)
    val px = constraints.maxWidth
    fun sized(k: Float) = base.copy(fontSize = style.fontSize * k, lineHeight = style.lineHeight * k)
    val words = text.split(' ')
    val k = remember(text, base, px, LocalDensity.current) {
        shrinkToFit { k -> words.all { measurer.measure(it, sized(k), softWrap = false, maxLines = 1).size.width + 1 <= px } }.coerceAtLeast(SMALLEST_NAME)
    }
    Text(text, color = color, style = sized(k), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
