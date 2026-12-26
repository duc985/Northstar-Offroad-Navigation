package app.northstar.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.NavState
import app.northstar.core.nav.Obstacle
import app.northstar.core.nav.ObstacleKind
import app.northstar.core.nav.seenFrom
import app.northstar.core.units
import app.northstar.ui.MapNumber
import kotlin.math.abs

/** Gate, barrier or ford tapped on the map: what it is and how far along the track, and the ones after it. */
@Composable
internal fun ObstacleDialog(o: Obstacle, nav: NavState?, tracks: TrackController, onTrackInfo: () -> Unit, onDismiss: () -> Unit) {
    val seen = nav?.match?.let { m -> tracks.trackData?.surface?.obstacles?.onTrack?.seenFrom(o, m.alongM, nav.reversed) }
    ToolDialog(o.label, onDismiss, maxWidth = 440.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ObstacleBadge(o.kind, 56)
            if (seen != null) Column {
                Text(units.shortDistance(abs(seen.aheadM)), color = Color.White, fontSize = 34.sp, style = MapNumber)
                Text(if (seen.aheadM >= 0) "ahead on the track" else "behind you", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
            }
        }
        val next = seen?.next.orEmpty()
        if (next.isNotEmpty()) {
            ToolHint("After that")
            for (n in next) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ObstacleBadge(n.item.kind, 32)
                Text(n.item.label, color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f))
                Text(units.shortDistance(n.distanceM), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        PanelButton("Track info", MaterialTheme.colorScheme.surfaceContainerHighest, Color.White, onClick = onTrackInfo)
    }
}

/** The same letter and color as on the map. */
@Composable
private fun ObstacleBadge(kind: ObstacleKind, size: Int) {
    val (letter, color) = when (kind) {
        ObstacleKind.GATE -> "G" to Color(0xFFEF6C00)
        ObstacleKind.BARRIER -> "B" to Color(0xFFD50000)
        ObstacleKind.FORD -> "F" to Color(0xFF1565C0)
    }
    Box(Modifier.size(size.dp).background(Color.White, CircleShape).padding((size / 14).dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(letter, color = Color.White, fontSize = (size * 0.42f).sp, fontWeight = FontWeight.Bold)
    }
}
