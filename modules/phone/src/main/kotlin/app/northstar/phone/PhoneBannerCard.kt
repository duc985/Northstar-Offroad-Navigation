package app.northstar.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.phone.PhoneBanner
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.accentColors
import app.northstar.ui.depth

/**
 * A message or a call over the map: who, and what in two lines at most. A tap hides it ([onHide]; null = only a picture of it). The
 * frame of the remote passes it by: it would be gone before the rider gets there.
 */
@Composable
internal fun PhoneBannerCard(b: PhoneBanner.Shown, hideText: Boolean, modifier: Modifier = Modifier, onHide: (() -> Unit)? = null) {
    val n = b.note
    val color = if (n.call) NorthstarColors.Trail else accentColors.accent
    BoxWithConstraints(modifier.widthIn(max = 560.dp).fillMaxWidth()) {
        // The map beside the panels of the dashboard is small
        val small = maxWidth < 420.dp
        Row(
            Modifier.fillMaxWidth().depth(SHAPE, NorthstarColors.Tile, null).border(2.dp, color, SHAPE).clip(SHAPE)
                .then(if (onHide != null) Modifier.focusProperties { canFocus = false }.clickable(onClickLabel = "Hide", onClick = onHide) else Modifier)
                .padding(horizontal = if (small) 12.dp else 16.dp, vertical = if (small) 8.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(if (small) 10.dp else 14.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(if (small) 40.dp else 52.dp).background(color, CircleShape), Alignment.Center) {
                Icon(if (n.call) NorthstarIcons.Call else NorthstarIcons.Message, null, Modifier.size(if (small) 24.dp else 30.dp), NorthstarColors.Night)
            }
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        n.title.ifEmpty { n.appName.ifEmpty { if (n.call) "Unknown caller" else "iPhone" } }, Modifier.weight(1f, fill = false),
                        color = NorthstarColors.Text, fontSize = if (small) 19.sp else 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (b.more > 0) Text("+${b.more}", color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Text(
                    if (n.call) "Incoming call" else if (hideText || n.text.isEmpty()) "New message" else n.text,
                    color = NorthstarColors.Text, fontSize = if (small) 16.sp else 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (!small && n.appName.isNotEmpty() && n.title.isNotEmpty())
                    Text(n.appName, color = NorthstarColors.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val SHAPE = RoundedCornerShape(18.dp)
