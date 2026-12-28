package app.northstar.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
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
