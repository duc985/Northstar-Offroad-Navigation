package app.northstar.screen

import app.northstar.ui.depth
import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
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
import app.northstar.location.NavService
import app.northstar.obd.ObdHub
import app.northstar.obd.ObdLink
import app.northstar.obd.ObdPickerDialog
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
internal val DASH_BAR_HEIGHT = 122.dp

/**
 * Bottom of the dashboard: the rev bar (filled by the OBD2 adapter, [ObdHub]) and the
 * button bar: Home (dashboard), Map (map alone), GPX manager, SOS (position for rescue, [SosCard]), Apps (Android home screen), Settings, Exit.
 */
@Composable
internal fun DashBar(
    fullMap: Boolean, settings: Settings, onHome: () -> Unit, onMap: () -> Unit, onMenuAt: (MenuPage) -> Unit, onSettings: (SettingsSection?) -> Unit, modifier: Modifier,
) {
    val context = LocalContext.current
    Column(modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val obd by ObdHub.state.collectAsState()
        var picking by remember { mutableStateOf(false) }
        var sos by remember { mutableStateOf(false) }
        if (sos) SosCard { sos = false }
        if (picking) ObdPickerDialog(settings) { picking = false }
        RevBar(
            rpm = obd.rpm, maxRpm = settings.maxRpm, link = obd.link.takeIf { settings.obdEnabled } ?: ObdLink.OFF, onObd = { picking = true },
            modifier = Modifier.fillMaxWidth().height(44.dp).clickable(onClickLabel = "OBD2 settings") { onSettings(SettingsSection.OBD) },
        )
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val m = Modifier.weight(1f).fillMaxHeight()
            BarButton(NorthstarIcons.Home, "Home", !fullMap, m, onHome)
            BarButton(NorthstarIcons.Map, "Map", fullMap, m, onMap)
            BarButton(NorthstarIcons.Route, "GPX", false, m) { onMenuAt(MenuPage.TRACKS) }
            BarButton(NorthstarIcons.Sos, "SOS", false, m) { sos = true }
            BarButton(NorthstarIcons.Apps, "Apps", false, m) {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            BarButton(NorthstarIcons.Settings, "Settings", false, m) { onSettings(null) }
            BarButton(NorthstarIcons.Power, "Exit", false, m) {
                NavService.stop(context)
                (context as? Activity)?.finishAndRemoveTask()
            }
        }
    }
}

/**
 * Rev bar: segments up to [maxRpm], growing from 30 % to full height (a wedge like a classic tacho strip), the last
 * fifth red. Without data the segments stay dark. "OBD2" at the end is green when the adapter is connected
 * (amber while searching); a tap on it opens the adapter choice.
 */
@Composable
private fun RevBar(rpm: Int?, maxRpm: Int, link: ObdLink, onObd: () -> Unit, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("RPM", color = NorthstarColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Canvas(Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp)) {
            val n = 40
            val gap = 3.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            val lit = rpm?.let { (it.toFloat() / maxRpm.coerceAtLeast(1) * n).roundToInt().coerceIn(0, n) } ?: 0
            for (i in 0 until n) {
                val red = i >= n * 0.8
                val on = i < lit
                val c = when {
                    on && red -> NorthstarColors.Danger
                    on -> NorthstarColors.Trail
                    red -> NorthstarColors.Danger.copy(alpha = 0.18f)
                    else -> NorthstarColors.Raised
                }
                // Height rises with the rpm: 30 % at the left, full height at the right, bottom-aligned
                val h = size.height * (0.3f + 0.7f * i / (n - 1))
                drawRoundRect(c, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(2.dp.toPx()))
            }
        }
        val obdColor = when (link) { ObdLink.CONNECTED -> Color(0xFF43A047); ObdLink.SEARCHING -> Color(0xFFFFB300); ObdLink.OFF -> NorthstarColors.Muted }
        Column(
            Modifier.width(64.dp).fillMaxHeight().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Choose OBD2 adapter", onClick = onObd),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            if (link == ObdLink.CONNECTED && rpm != null) Text(rpm.toString(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("OBD2", color = obdColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.depth(RoundedCornerShape(14.dp), if (active) MaterialTheme.colorScheme.primary else NorthstarColors.Tile, pressed = active)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val fg = if (active) MaterialTheme.colorScheme.onPrimary else Color.White
        Icon(icon, label, tint = fg, modifier = Modifier.size(28.dp))
        Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}
