package app.northstar.screen

import app.northstar.core.units
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.fuel.TripMeters
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import kotlinx.coroutines.delay

/**
 * One trip meter row on the fuel panel: "Trip 1   123.4 km". A tap arms it ("Reset?" in yellow), a second tap within
 * 4 s sets it back to 0 – one accidental touch with a glove never clears it.
 */
@Composable
internal fun TripRow(trip: Int, km: Double) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(4_000); armed = false } }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = if (armed) "Reset trip $trip" else "Arm reset of trip $trip") {
                if (armed) { TripMeters.reset(trip); armed = false } else armed = true
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(NorthstarIcons.Route)
        Text("Trip $trip", color = NorthstarColors.Muted, fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (armed) {
            Text("Reset?", color = NorthstarColors.Attention, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
        } else {
            Text(units.distance(km * 1000, 1), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
