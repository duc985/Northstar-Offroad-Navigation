package app.northstar.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.FuelNotice
import app.northstar.core.units
import app.northstar.ui.FitText
import app.northstar.ui.MapNumber
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons

// The fuel warning (Settings › Functions "Fuel on track"): a whole card in yellow (reaches the next station, but only just)
// or red (doesn't reach it), so it is seen without reading. What it says: core FuelNotice.

private val SHAPE = RoundedCornerShape(14.dp)
private val INK = NorthstarColors.OnSignal

private fun Modifier.notice(n: FuelNotice, onOpen: (() -> Unit)?, onHide: (() -> Unit)?) =
    clip(SHAPE).background(if (n.short) NorthstarColors.Danger else NorthstarColors.Warn).then(
        when {
            onOpen != null -> Modifier.clickable(role = Role.Button, onClickLabel = "Fuel station", onClick = onOpen)
            onHide != null -> Modifier.clickable(role = Role.Button, onClickLabel = "Hide", onClick = onHide)
            else -> Modifier
        },
    )

/** ✕, large enough for gloves: next to it a tap opens the station. */
@Composable
private fun Hide(onHide: () -> Unit, modifier: Modifier) =
    Box(modifier.clip(SHAPE).clickable(role = Role.Button, onClickLabel = "Hide", onClick = onHide), contentAlignment = Alignment.Center) {
        Icon(NorthstarIcons.Close, "Hide", tint = INK, modifier = Modifier.size(24.dp))
    }

/** In one row, for the fuel panel and the bottom of the map. [onOpen]: a tap opens the station (null = there is none); [onHide]: ✕ hides it. */
@Composable
internal fun FuelNoticeRow(n: FuelNotice, modifier: Modifier, onOpen: (() -> Unit)?, onHide: (() -> Unit)? = null) = Row(
    modifier.notice(n, onOpen, onHide).heightIn(min = if (onHide != null) 56.dp else 48.dp).padding(start = 10.dp, end = if (onHide != null) 0.dp else 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Icon(NorthstarIcons.Fuel, null, tint = INK, modifier = Modifier.size(28.dp))
    BoxWithConstraints(Modifier.weight(1f).padding(vertical = 5.dp)) {
        // Too narrow for both: the station's whole name says more than "Fuel on track · ES…"
        val style = LocalTextStyle.current.merge(TextStyle(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold))
        val both = n.title() + (n.station?.let { " · $it" } ?: "")
        val fits = with(LocalDensity.current) { rememberTextMeasurer().measure(both, style, softWrap = false, maxLines = 1).size.width + 1 <= maxWidth.toPx() }
        val room = maxWidth
        Column {
            if (n.station == null) FitText(both, INK, style, room) else Text(if (fits) both else n.station ?: both, color = INK, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FitText(n.margin(), INK, TextStyle(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold), room)
        }
    }
    n.distanceM?.let { m ->
        Column(horizontalAlignment = Alignment.End) {
            Text(units.longDistance(m), color = INK, fontSize = 22.sp, lineHeight = 25.sp, style = MapNumber, maxLines = 1, softWrap = false)
            detour(n)?.let { Text(it, color = INK, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
        }
    }
    if (onHide != null) Hide(onHide, Modifier.size(56.dp))
}

/** Narrow, on the map below the card of the followed track. */
@Composable
internal fun FuelNoticeCard(n: FuelNotice, modifier: Modifier, onOpen: (() -> Unit)?, onHide: () -> Unit) = Row(
    modifier.notice(n, onOpen, onHide).padding(end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(NorthstarIcons.Fuel, null, tint = INK, modifier = Modifier.padding(top = 8.dp).size(30.dp))
        Hide(onHide, Modifier.size(56.dp))
    }
    BoxWithConstraints(Modifier.weight(1f).padding(vertical = 8.dp)) {
        val room = maxWidth
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            n.distanceM?.let { FitText(units.longDistance(it), INK, MapNumber.copy(fontSize = 26.sp), room) }
            detour(n)?.let { FitText(it, INK, MapNumber.copy(fontSize = 14.sp), room) }
            Text(n.title().lowercase(), color = INK, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
            n.station?.let { Text(it, color = INK, fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Text(n.margin(), color = INK, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
        }
    }
}

private fun detour(n: FuelNotice): String? = n.detourM.takeIf { it >= 100 }?.let { "+${units.longDistance(it)}" }
