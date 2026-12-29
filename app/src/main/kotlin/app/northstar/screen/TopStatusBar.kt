package app.northstar.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.core.nav.NavState
import app.northstar.module.DeviceLink
import app.northstar.module.StatusChip
import app.northstar.modules.Modules
import app.northstar.obd.ObdHub
import app.northstar.obd.ObdLink
import app.northstar.settings.Settings
import app.northstar.ui.GpsQuality
import app.northstar.ui.NorthstarColors
import app.northstar.ui.StatusLine

private val TEXT_SIZE = 12.sp
/** Only the markers ("● REC"): they say whether the ride is recorded, so large enough for a glance. */
private val CHIP_SIZE = 17.sp

/**
 * The status line (battery, clock, module markers, sunset · GPS, altitude · Bluetooth devices) once for the whole screen: small plain text in its
 * own narrow strip at the very top. [content] (map, dashboard, menu) starts below it, so it never covers a button.
 * Shown when the setting is on, or alone with the module markers (e.g. "● REC") when it is off; without it the
 * content has the whole screen.
 */
@Composable
internal fun TopStatusBar(gps: GpsStatus, nav: NavState?, chips: List<StatusChip>, settings: Settings, content: @Composable () -> Unit) {
    val shown = settings.showStatusLine || chips.isNotEmpty()
    // Right of the line: OBD2 (when switched on) and the Bluetooth devices of the switched-on modules
    val obd by ObdHub.state.collectAsState()
    val moduleDevices by Modules.devices.collectAsState(emptyList())
    val devices = listOfNotNull(DeviceLink(if (settings.wunderLinqData) "WLQ" else "OBD2", obd.link == ObdLink.CONNECTED).takeIf { settings.engineData }) + moduleDevices
    val density = LocalDensity.current
    val size = if (settings.showStatusLine) TEXT_SIZE else CHIP_SIZE
    val line = with(density) { (size * 1.3f).toDp() }
    // Camera cutout at the top (phone held upright): the text goes right below it
    val strip = if (shown) with(density) { WindowInsets.displayCutout.getTop(this).toDp() } + line else 0.dp
    Box(Modifier.fillMaxSize().background(NorthstarColors.Night)) {
        // Always the same place in the composition: switching the line on or off must not rebuild the map.
        // The strip already contains the top inset – what is below must not add it again
        // (clipped: the map draws beyond its bounds)
        Box(Modifier.fillMaxSize().padding(top = strip).clipToBounds().consumeWindowInsets(PaddingValues(top = strip))) { content() }
        if (shown) StatusLine(
            gps.nowMs, gps.battery.first, gps.battery.second, if (gps.gpsOk) nav?.altitudeM else null,
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = strip - line).height(line).wrapContentHeight()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).padding(horizontal = 8.dp),
            chips = chips, chipsOnly = !settings.showStatusLine, fontSize = size,
            gps = if (settings.showGpsStatus) GpsQuality(gps.gpsOk && nav != null, nav?.fix?.accuracyM) else null,
            // Riding aid: sunset and daylight left at the position (offline, screen/RidingAids.kt)
            daylight = nav?.fix?.takeIf { settings.daylight }?.let { daylightText(it.lat, it.lon, gps.nowMs) },
            devices = devices,
        )
    }
}
