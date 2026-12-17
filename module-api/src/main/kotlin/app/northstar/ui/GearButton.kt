package app.northstar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Visible size of every settings gear (map, dashboard panels, GPX page) – one size everywhere. */
val GEAR_SIZE = 40.dp

/** Touch area around it: larger than the box, so it is easy to hit with gloves. */
val GEAR_TOUCH = 48.dp

/** The settings gear: a small rounded square with the gear icon, the same everywhere it appears. */
@Composable
fun GearButton(description: String, modifier: Modifier = Modifier, color: Color = NorthstarColors.Raised, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.size(GEAR_TOUCH)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(GEAR_SIZE).depth(shape, color, null).clip(shape).indication(interaction, ripple()),
            contentAlignment = Alignment.Center,
        ) { Icon(NorthstarIcons.Settings, description, tint = Color.White, modifier = Modifier.size(22.dp)) }
    }
}
