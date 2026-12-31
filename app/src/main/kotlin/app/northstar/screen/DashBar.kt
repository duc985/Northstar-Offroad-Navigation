package app.northstar.screen

import app.northstar.ui.frameAround
import app.northstar.ui.shownMark
import app.northstar.ui.ButtonSymbol
import app.northstar.ui.FocusInk
import app.northstar.ui.buttonFace
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.obd.ObdHub
import app.northstar.settings.Settings
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.northstar.ui.NorthstarColors
import app.northstar.ui.NorthstarIcons
import app.northstar.ui.MenuPage
import app.northstar.ui.SettingsSection
import kotlin.math.roundToInt

/** Height of the dashboard's bottom part (rev bar + buttons). */
internal val DASH_BAR_HEIGHT = 136.dp
/** Without the rev bar (apps dashboard, no engine data): only the buttons. */
internal val DASH_BUTTONS_HEIGHT = 72.dp

/**
 * Bottom of the dashboard: the rev bar (filled by the OBD2 adapter, [ObdHub]) and the
 * button bar: Home (dashboard), Map (map alone), GPX manager, SOS (position for rescue, [SosCard]), Apps (Android home screen), Settings, Exit.
 * With the apps dashboard on, Home toggles between the riding dashboard and the apps dashboard ([homePage] 0 / 1,
 * shown as two dots; null = no second dashboard); on the apps dashboard and without engine data the rev bar is left out ([showRev]).
 */
@Composable
internal fun DashBar(
    fullMap: Boolean, settings: Settings, homePage: Int?, showRev: Boolean, onHome: () -> Unit, onMap: () -> Unit, onMenuAt: (MenuPage) -> Unit, onSettings: (SettingsSection?) -> Unit, modifier: Modifier,
) {
    val context = LocalContext.current
    val exit = rememberExit()
    val frame = LocalRemoteFrame.current
    Column(modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val obd by ObdHub.state.collectAsState()
        var sos by remember { mutableStateOf(false) }
        if (sos) SosCard { sos = false }
        if (showRev) RevBar(
            rpm = obd.rpm, maxRpm = settings.maxRpm, link = obd.link,
            modifier = Modifier.fillMaxWidth().height(58.dp).notFramed().clickable(onClickLabel = "OBD2 settings") { onSettings(SettingsSection.OBD) },
        )
        Row(Modifier.fillMaxWidth().weight(1f).focusGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val m = Modifier.weight(1f).fillMaxHeight()
            BarButton(NorthstarIcons.Home, "Home", !fullMap, m, dots = homePage, onClick = onHome)
            BarButton(NorthstarIcons.Map, "Map", fullMap, m, onClick = onMap)
            BarButton(NorthstarIcons.Route, "GPX", false, m.focusRequester(frame.dashboard.start)) { onMenuAt(MenuPage.TRACKS) }
            BarButton(NorthstarIcons.Sos, "SOS", false, m, signal = NorthstarColors.Sos) { sos = true }
            BarButton(NorthstarIcons.Apps, "Apps", false, m) {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            BarButton(NorthstarIcons.Settings, "Settings", false, m) { onSettings(null) }
            BarButton(NorthstarIcons.Power, "Exit", false, m, onClick = exit)
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, active: Boolean, modifier: Modifier, dots: Int? = null, signal: Color? = null, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.buttonFace(shape, NorthstarColors.Tile, focused, active).shownMark(active && !focused)
            .clip(shape)
            .clickable(touch, frameAround(shape), role = Role.Button, onClickLabel = label, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val fg = if (focused) FocusInk else Color.White
        ButtonSymbol(icon, label, focused, active, signal = signal)
        Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
        // Which of the two dashboards is shown: the filled dot
        if (dots != null) Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..1) Box(Modifier.size(7.dp).clip(CircleShape).background(if (active && i == dots) fg else fg.copy(alpha = 0.3f)))
        }
    }
}
