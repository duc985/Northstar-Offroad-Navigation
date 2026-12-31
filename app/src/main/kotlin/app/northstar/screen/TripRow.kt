package app.northstar.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.TripMarks
import app.northstar.core.units
import app.northstar.fuel.TripMeters
import app.northstar.ui.FitText
import app.northstar.ui.NorthstarColors
import app.northstar.ui.accentColors
import app.northstar.ui.buttonFace
import kotlinx.coroutines.delay

private val TILE = RoundedCornerShape(8.dp)
private val FIGURE = TextStyle(fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)

/** The trips marked for "Reset" ([FuelReset]); gone after a while without a tap. */
@Composable
internal fun rememberTripMarks(): MutableState<TripMarks> {
    val marks = remember { mutableStateOf(TripMarks()) }
    LaunchedEffect(marks.value) { if (!marks.value.tank) { delay(TripMarks.FORGET_MS); marks.value = TripMarks() } }
    return marks
}

/**
 * Trip 1 and Trip 2 side by side, high enough for a glove. A tap marks one for "Reset", another one takes the mark away:
 * a trip alone never resets anything.
 */
@Composable
internal fun TripTiles(marks: MutableState<TripMarks>, modifier: Modifier) {
    val trips by TripMeters.state.collectAsState()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (trip in 1..2) TripTile(trip, trips.km(trip), marks) }
}

@Composable
private fun RowScope.TripTile(trip: Int, km: Double, marks: MutableState<TripMarks>) {
    val marked = trip in marks.value
    BoxWithConstraints(
        Modifier.weight(1f).fillMaxHeight().buttonFace(TILE, NorthstarColors.Inset, focused = false, selected = marked).clip(TILE)
            .toggleable(marked, role = Role.Checkbox) { marks.value = marks.value.toggled(trip) }.padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val room = maxWidth
        Column {
            // The mark beside the name leaves the figure the whole width
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Trip $trip", color = NorthstarColors.Muted, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Mark(marked)
            }
            FitText(units.distance(km * 1000, 1), Color.White, FIGURE, room)
        }
    }
}

/** An empty ring, or filled with a tick. */
@Composable
private fun Mark(marked: Boolean) {
    val fill = accentColors.accent; val tick = accentColors.onAccent
    Canvas(Modifier.padding(start = 4.dp).size(18.dp)) {
        val w = size.width
        if (!marked) { drawCircle(NorthstarColors.Muted, w / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx())); return@Canvas }
        drawCircle(fill)
        val pen = 2.5.dp.toPx(); val low = Offset(w * 0.44f, w * 0.68f)
        drawLine(tick, Offset(w * 0.27f, w * 0.52f), low, pen, StrokeCap.Round)
        drawLine(tick, low, Offset(w * 0.73f, w * 0.34f), pen, StrokeCap.Round)
    }
}

/** A figure below its name. */
@Composable
internal fun Figure(label: String, value: String, modifier: Modifier, color: Color = Color.White) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Text(label, color = NorthstarColors.Muted, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1)
        Text(value, color = color, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}
