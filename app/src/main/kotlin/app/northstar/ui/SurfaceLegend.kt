package app.northstar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.northstar.core.nav.SurfaceClass
import app.northstar.map.TracksLayer

/** The color a surface has on the map ("Track by surface"), the same in the track info. */
internal fun surfaceColor(c: SurfaceClass) = if (c == SurfaceClass.UNKNOWN) Color.Gray else Color(TracksLayer.SURFACE_COLORS[c.ordinal])

/** Fill with a thin light edge: the dark gray of paved roads would vanish on the dark cards. */
internal fun Modifier.surfaceSwatch(c: SurfaceClass) = RoundedCornerShape(3.dp).let { shape ->
    background(surfaceColor(c), shape).border(1.dp, Color.White.copy(alpha = 0.35f), shape)
}

/** Which color is which surface, below the switch "Track by surface"; paved stretches keep the color of the track. */
@Composable
internal fun SurfaceLegend() {
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (c in SurfaceClass.entries) if (c != SurfaceClass.PAVED && c != SurfaceClass.UNKNOWN) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 26.dp, height = 8.dp).surfaceSwatch(c))
                Text(c.name.lowercase(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp))
            }
        }
        Text("Asphalt keeps the track's color", style = MaterialTheme.typography.bodySmall)
    }
}
