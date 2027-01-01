package app.northstar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.CurveHint
import app.northstar.core.nav.Hint
import app.northstar.core.nav.Hints
import app.northstar.core.nav.RoundaboutHint
import app.northstar.core.nav.TurnHint
import app.northstar.core.route.Maneuver
import app.northstar.core.units

// What comes next and what comes after it in one field: on the map ([HintBox]) and in the dashboards ([HintPanel]).

/** Its picture: the curve, the roundabout or the turn. */
@Composable
internal fun HintSign(hint: Hint, size: Dp) = when (hint) {
    is CurveHint -> CurveSign(hint.curve, Modifier.size(size))
    is RoundaboutHint -> RoundaboutSymbol(hint.pass, hint.exit, Modifier.size(size))
    is TurnHint -> TurnSign(hint.step.maneuver, size)
}

/** In words; [short]: without what the picture says. */
internal fun hintLabel(hint: Hint, short: Boolean = false): String = when (hint) {
    is CurveHint -> curveLabel(hint.curve)
    is RoundaboutHint -> roundabout(hint.exit, hint.street, short)
    is TurnHint -> hint.step.let { s ->
        when (s.maneuver) {
            Maneuver.ARRIVE -> "destination"
            // Its picture has no number
            Maneuver.ROUNDABOUT -> roundabout(s.exit, s.street, short = false)
            else -> s.street ?: maneuverLabel(s.maneuver)
        }
    }
}

private fun roundabout(exit: Int?, street: String?, short: Boolean) =
    if (short && exit != null && street != null) street else listOfNotNull(roundaboutLabel(exit), street).joinToString(" · ")

private fun hintColor(hint: Hint): Color = when (hint) {
    is CurveHint -> severityColor(hint.curve.severity)
    is RoundaboutHint -> NorthstarColors.Attention
    is TurnHint -> Color.White
}

/** How far behind the next one: "330 m", "1.4 km". Never "now": there is still something before it. */
private fun thenDistance(m: Double) = if (m < units.shortLimitM) units.shortDistance(m) else units.distance(m, 1)

private val LINE = Color.White.copy(alpha = 0.28f)
private val THEN_DISTANCE = TextStyle(fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)

/** On the map: the next one large, below a line the one after it with its distance from there. */
@Composable
internal fun HintBox(hints: Hints, modifier: Modifier = Modifier) {
    val next = hints.next
    Column(modifier.mapCard().padding(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val size = if (maxWidth < 150.dp) 54.dp else 64.dp
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HintSign(next, size)
                FitText(curveDistance(next.distanceM), Color.White, MapNumber.copy(fontSize = 28.sp), this@BoxWithConstraints.maxWidth - size - 8.dp)
            }
        }
        Text(hintLabel(next), color = hintColor(next), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        hints.then?.let { then ->
            Box(Modifier.padding(vertical = 7.dp).fillMaxWidth().height(1.dp).background(LINE))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val room = maxWidth - 36.dp - 8.dp
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HintSign(then, 36.dp)
                    Column {
                        ThenDistance(then, room)
                        Text(hintLabel(then, short = true), color = NorthstarColors.Muted, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThenDistance(then: Hint, room: Dp) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text("then ", color = NorthstarColors.Muted, fontSize = 13.sp, maxLines = 1, softWrap = false)
    FitText(thenDistance(then.distanceM), Color.White, THEN_DISTANCE, room - 40.dp)
}

private val BELOW_FROM = 104.dp
private val BELOW_HEIGHT = 48.dp
private val BESIDE_FROM = 240.dp
private val BESIDE_WIDTH = 64.dp
/** Room beside the next one's picture that "then", its picture and its distance need. */
private val INSTEAD_FROM = 118.dp
private val STACKED_THEN = 24.dp

/**
 * In the dashboard's own field of [width] × [height]: the second one below the first where there is height for it, else at
 * the side; too narrow for that (phone), in place of the next one's words, which its picture tells too. [figure]: font size of its distance.
 */
@Composable
internal fun HintPanel(hints: Hints, width: Dp, height: Dp, figure: TextUnit, narrow: Boolean) {
    val next = hints.next
    val then = hints.then
    val gap = if (narrow) 6.dp else 10.dp
    val below = then != null && height >= BELOW_FROM
    val beside = then != null && !below && width >= BESIDE_FROM
    val instead = then != null && !below && !beside
    val main = if (below) height - BELOW_HEIGHT else height
    val sign = minOf(main, width * if (narrow || beside) 0.3f else 0.36f)
    val room = width - sign - gap - if (beside) BESIDE_WIDTH + 1.dp + gap * 2 else 0.dp
    if (instead && room < INSTEAD_FROM) { StackedHints(next, then, width, height, figure); return }
    Column {
        Row(Modifier.fillMaxWidth().height(main), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            HintSign(next, sign)
            Column(Modifier.weight(1f)) {
                // Better smaller than cut: a distance without its unit would mislead
                FitText(curveDistance(next.distanceM), Color.White, MapNumber.copy(fontSize = figure), room)
                val style = TextStyle(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
                // The angle is in the shape too
                if (instead) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("then", color = NorthstarColors.Muted, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    HintSign(then, 28.dp)
                    FitText(thenDistance(then.distanceM), Color.White, THEN_DISTANCE.copy(fontSize = 16.sp), (room - 74.dp).coerceAtLeast(30.dp))
                } else if (next is TurnHint || next is RoundaboutHint && next.street != null) Text(hintLabel(next, short = narrow || beside), color = hintColor(next), style = style, maxLines = if (main < 80.dp) 1 else 2, overflow = TextOverflow.Ellipsis)
                else FitText(if (next is CurveHint) hintLabel(next).substringBeforeLast(' ') else hintLabel(next), hintColor(next), style.copy(fontSize = 16.sp), room)
            }
            if (beside) {
                Box(Modifier.width(1.dp).fillMaxHeight(0.8f).background(LINE))
                Column(Modifier.width(BESIDE_WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("then", color = NorthstarColors.Muted, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1)
                    HintSign(then, minOf(36.dp, height * 0.42f))
                    FitText(thenDistance(then.distanceM), Color.White, THEN_DISTANCE.copy(fontSize = 16.sp, lineHeight = 18.sp), BESIDE_WIDTH)
                }
            }
        }
        if (below) {
            Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(1.dp).background(LINE))
            Row(Modifier.fillMaxWidth().height(37.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("then", color = NorthstarColors.Muted, fontSize = 13.sp, maxLines = 1)
                HintSign(then, 36.dp)
                Text(thenDistance(then.distanceM), color = Color.White, style = THEN_DISTANCE, maxLines = 1, softWrap = false)
                // Half a street name helps nobody. The angle is in the shape too, and with a large font it was cut ("medium left 9…")
                if (width >= 250.dp) FitName(
                    if (then is CurveHint) hintLabel(then).substringBeforeLast(' ') else hintLabel(then, short = true), NorthstarColors.Muted,
                    TextStyle(fontSize = 12.sp, lineHeight = 14.sp), maxLines = 2, Modifier.weight(1f),
                )
            }
        }
    }
}

/** A narrow field on a phone: each one has the whole width, so that no distance is cut. The word only where it fits. */
@Composable
private fun StackedHints(next: Hint, then: Hint, width: Dp, height: Dp, figure: TextUnit) {
    val gap = 6.dp
    val sign = (height - STACKED_THEN - 4.dp).coerceIn(STACKED_THEN, (width * 0.33f).coerceIn(STACKED_THEN, 44.dp))
    val word = if (width >= 110.dp) 28.dp + gap else 0.dp
    Column(Modifier.height(height), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        Row(Modifier.height(sign), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            HintSign(next, sign)
            FitText(curveDistance(next.distanceM), Color.White, MapNumber.copy(fontSize = figure), width - sign - gap)
        }
        Row(Modifier.height(STACKED_THEN), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            if (word > 0.dp) Text("then", color = NorthstarColors.Muted, fontSize = 13.sp, maxLines = 1, softWrap = false)
            HintSign(then, STACKED_THEN)
            FitText(thenDistance(then.distanceM), Color.White, THEN_DISTANCE.copy(fontSize = 16.sp), width - STACKED_THEN - gap - word)
        }
    }
}
