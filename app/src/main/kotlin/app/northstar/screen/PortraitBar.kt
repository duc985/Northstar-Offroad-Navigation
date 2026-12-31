package app.northstar.screen

import app.northstar.ui.frameAround
import app.northstar.ui.ButtonSymbol
import app.northstar.ui.FocusInk
import app.northstar.ui.buttonFace
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.focusGroup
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.ui.MenuPage
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.SettingsSection

// The dashboard's button bar for portrait and phones: the dashboard itself (speed, fuel, rev bar) only makes sense in
// landscape on a tablet, but its buttons stay the main screen's way into GPX, SOS, Apps, Settings and Exit.

/** Height of the portrait bar's buttons, without the system navigation bar below them. */
private val PORTRAIT_BAR_BUTTONS = 72.dp

/** Room for the system navigation bar below the portrait bar. */
@Composable
internal fun navigationBarBottom(): Dp = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }

/** Height the portrait bar takes at the bottom of the screen, the system navigation bar included. */
@Composable
internal fun portraitBarHeight(): Dp = PORTRAIT_BAR_BUTTONS + 12.dp + navigationBarBottom()

/** "Home" and "Map" for the dashboard in portrait: the page shown ([fullMap] = the map alone) and how many there are. */
internal class BarPages(val page: Int, val count: Int, val fullMap: Boolean, val narrow: Boolean, val onHome: () -> Unit, val onMap: () -> Unit)

/**
 * Bottom bar in portrait (and on phones in landscape with the dashboard on): GPX, SOS, Apps, Settings, Exit – icon over label, so five fit on a phone.
 * With the dashboard in portrait ([pages]) also Home and Map; a phone has no room for Map and Apps then.
 */
@Composable
internal fun PortraitBar(onMenuAt: (MenuPage) -> Unit, onSettings: (SettingsSection?) -> Unit, modifier: Modifier, pages: BarPages? = null) {
    val context = LocalContext.current
    val exit = rememberExit()
    var sos by remember { mutableStateOf(false) }
    if (sos) SosCard { sos = false }
    val narrow = pages?.narrow == true
    val frame = LocalRemoteFrame.current
    Row(
        // Dark ground: the map must not show between and below the buttons
        modifier.background(NorthstarColors.Night).padding(bottom = navigationBarBottom()).padding(horizontal = 8.dp, vertical = 6.dp).height(if (narrow) 64.dp else PORTRAIT_BAR_BUTTONS).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val m = Modifier.weight(1f).fillMaxHeight()
        if (pages != null) {
            // The remote's frame starts here: A goes on to the next page
            PortraitButton(NorthstarIcons.Home, "Home", m.focusRequester(frame.dashboard.start), !pages.fullMap, pages, onClick = pages.onHome)
            if (!narrow) PortraitButton(NorthstarIcons.Map, "Map", m, pages.fullMap, onClick = pages.onMap)
        }
        PortraitButton(NorthstarIcons.Route, "GPX", m) { onMenuAt(MenuPage.TRACKS) }
        PortraitButton(NorthstarIcons.Sos, "SOS", m, signal = NorthstarColors.Sos) { sos = true }
        if (!narrow) PortraitButton(NorthstarIcons.Apps, "Apps", m) {
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        PortraitButton(NorthstarIcons.Settings, "Settings", m) { onSettings(null) }
        PortraitButton(NorthstarIcons.Power, "Exit", m, onClick = exit)
    }
}

@Composable
private fun PortraitButton(icon: ImageVector, label: String, modifier: Modifier, active: Boolean = false, dots: BarPages? = null, signal: Color? = null, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    Column(
        // No bar at the edge as in landscape: the dots are there
        modifier.buttonFace(shape, NorthstarColors.Tile, focused, active)
            .clip(shape)
            .clickable(touch, frameAround(shape), role = Role.Button, onClickLabel = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val fg = if (focused) FocusInk else Color.White
        ButtonSymbol(icon, label, focused, active, if (dots?.narrow == true) 28.dp else if (dots != null) 30.dp else 34.dp, signal)
        BasicText(
            label, Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp),
            style = LocalTextStyle.current.merge(TextStyle(color = fg, lineHeight = 16.sp, fontWeight = FontWeight.Bold)),
            maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 13.sp, stepSize = 0.5.sp),
        )
        // Which page is shown: the filled dot
        if (dots != null && dots.count > 1) Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0 until dots.count) Box(Modifier.size(6.dp).clip(CircleShape).background(if (active && i == dots.page) fg else fg.copy(alpha = 0.3f)))
        }
    }
}
