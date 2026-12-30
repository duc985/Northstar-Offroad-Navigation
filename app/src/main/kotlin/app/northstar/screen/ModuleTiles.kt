package app.northstar.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.modules.Modules
import app.northstar.ui.FocusInk
import app.northstar.ui.depth

/** Small tiles of the switched-on modules in the lower left of the map (cameras). */
@Composable
internal fun ModuleTiles(sideBySide: Boolean, modifier: Modifier = Modifier) {
    val enabled by Modules.enabled.collectAsState()
    for (m in enabled) key(m.id) { m.MapTiles(Modules.host, sideBySide, modifier) }
}

/** Short messages of modules at the top of the map: white, so they are seen at a glance; not touchable. */
@Composable
internal fun ModuleNotes(modifier: Modifier = Modifier) {
    val notes by Modules.mapNotes.collectAsState(emptyList())
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (n in notes) Row(
            Modifier.depth(CircleShape, Color.White, null).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(14.dp).background(n.color, CircleShape))
            Text(n.text, color = FocusInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}
