package app.northstar.screen

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.location.NavService
import app.northstar.ui.MenuPage
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SettingsSection
import app.northstar.ui.depth

// The dashboard's button bar for portrait and phones: the dashboard itself (speed, fuel, rev bar) only makes sense in
// landscape on a tablet, but its buttons stay the main screen's way into GPX, SOS, Apps, Settings and Exit.

/** Height of the portrait bar's buttons, without the system navigation bar below them. */
private val PORTRAIT_BAR_BUTTONS = 72.dp

/** Room for the system navigation bar below the portrait bar. */
@Composable
private fun navigationBarBottom(): Dp = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }

/** Height the portrait bar takes at the bottom of the screen, the system navigation bar included. */
@Composable
internal fun portraitBarHeight(): Dp = PORTRAIT_BAR_BUTTONS + 12.dp + navigationBarBottom()

/** Bottom bar in portrait (and on phones in landscape with the dashboard on): GPX, SOS, Apps, Settings, Exit – icon over label, so five fit on a phone. */
@Composable
internal fun PortraitBar(onMenuAt: (MenuPage) -> Unit, onSettings: (SettingsSection?) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    var sos by remember { mutableStateOf(false) }
    if (sos) SosCard { sos = false }
    Row(
        // Dark ground: the map must not show between and below the buttons
        modifier.background(NorthstarColors.Night).padding(bottom = navigationBarBottom()).padding(horizontal = 8.dp, vertical = 6.dp).height(PORTRAIT_BAR_BUTTONS),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val m = Modifier.weight(1f).fillMaxHeight()
        PortraitButton(NorthstarIcons.Route, "GPX", m) { onMenuAt(MenuPage.TRACKS) }
        PortraitButton(NorthstarIcons.Sos, "SOS", m) { sos = true }
        PortraitButton(NorthstarIcons.Apps, "Apps", m) {
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        PortraitButton(NorthstarIcons.Settings, "Settings", m) { onSettings(null) }
        PortraitButton(NorthstarIcons.Power, "Exit", m) {
            NavService.stop(context)
            (context as? Activity)?.finishAndRemoveTask()
        }
    }
}

@Composable
private fun PortraitButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.depth(RoundedCornerShape(14.dp), NorthstarColors.Tile)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(28.dp))
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}
